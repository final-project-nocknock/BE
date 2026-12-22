package com.nocknock.domain.category.controller;

import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.category.entity.Category;
import com.nocknock.domain.category.entity.Category.RecommendedChip;
import com.nocknock.domain.category.repository.CategoryRepository;
import com.nocknock.domain.category.service.CategoryDataValidator;
import com.nocknock.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.nocknock.domain.category.entity.Category.ChipType.AVOID;
import static com.nocknock.domain.category.entity.Category.ChipType.MUST_HAVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/01_erdcloud_import.sql,classpath:db/02_mysql_constraints.sql,classpath:db/03_auth_tokens.sql",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CategoryIntegrationTest {

    private static final String PATH = "/api/v1/categories";
    private static final String SEED_PATH = "/tmp/nocknock-categories-seed.sql";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("nocknock_category_test");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", MYSQL::getDriverClassName);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private AuthTokenRepository authTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryDataValidator categoryDataValidator;

    @BeforeEach
    void clearContainerDatabase() {
        jdbcTemplate.update("DELETE FROM products");
        jdbcTemplate.update("DELETE FROM advertisers");
        authTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        categoryRepository.deleteAllInBatch();
    }

    @Test
    void mapsJsonArraysToTypedRecordsAndReturnsSortedChips() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES (?, ?, ?)
                """, "검증용 품목", """
                [{"type":"AVOID","order":2,"content":"광택 있는 소재"},
                 {"type":"MUST_HAVE","order":2,"content":"물세탁 가능"},
                 {"type":"AVOID","order":1,"content":"큰 로고"},
                 {"type":"MUST_HAVE","order":1,"content":"거위털 충전재"}]
                """, "[\"검증 키워드\"]");
        Category category = categoryRepository.findAllByOrderByIdAsc().getFirst();

        assertEquals(List.of(
                new RecommendedChip(AVOID, 2, "광택 있는 소재"),
                new RecommendedChip(MUST_HAVE, 2, "물세탁 가능"),
                new RecommendedChip(AVOID, 1, "큰 로고"),
                new RecommendedChip(MUST_HAVE, 1, "거위털 충전재")
        ), category.getRecommendedChips());
        assertEquals(List.of("검증 키워드"), category.getClassificationKeywords());

        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + signup()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.categories[0].categoryId").value(category.getId()))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[0].content")
                        .value("거위털 충전재"))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[1].content")
                        .value("물세탁 가능"))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[2].content")
                        .value("큰 로고"))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[3].content")
                        .value("광택 있는 소재"))
                .andExpect(jsonPath("$.data.categories[0].classificationKeywords").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].classification_keywords").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].updatedAt").doesNotExist());
    }

    @Test
    void rejectsLegacyNullChipDuringStartupValidation() {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES ('기존 오류 품목', '[null]', '[]')
                """);

        assertThrows(IllegalStateException.class, () -> categoryDataValidator.run(null));
    }

    @Test
    void rejectsUnmappableLegacyJsonDuringStartupValidation() {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES ('기존 오류 품목',
                        '[{"type":"UNKNOWN","order":1,"content":"문구"}]', '[]')
                """);

        assertThrows(RuntimeException.class, () -> categoryDataValidator.run(null));
    }

    @Test
    void mapsEmptyJsonArraysToEmptyLists() {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES ('빈 배열 품목', JSON_ARRAY(), JSON_ARRAY())
                """);

        Category category = categoryRepository.findAllByOrderByIdAsc().getFirst();

        assertTrue(category.getRecommendedChips().isEmpty());
        assertTrue(category.getClassificationKeywords().isEmpty());
    }

    @Test
    void returnsAllSeededCategoriesEvenWhenNoProductsExist() throws Exception {
        seedSuccessfully();
        assertSeedCounts();
        assertEquals(0L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM products", Long.class));

        var result = mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + signup()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.categories.length()").value(4))
                .andReturn();
        JsonNode categories = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("categories");
        List<String> names = List.of("숏패딩", "롱패딩", "통학 백팩", "독서등");
        List<Integer> chipCounts = List.of(10, 10, 1, 1);
        List<Category> stored = categoryRepository.findAllByOrderByIdAsc();

        for (int index = 0; index < names.size(); index++) {
            JsonNode category = categories.path(index);
            assertEquals(names.get(index), category.path("name").asString());
            assertEquals(stored.get(index).getId().longValue(), category.path("categoryId").longValue());
            assertEquals(chipCounts.get(index).intValue(), category.path("recommendedChips").size());
            assertTrue(category.path("classificationKeywords").isMissingNode());
            assertTrue(category.path("classification_keywords").isMissingNode());
        }
    }

    @Test
    void returnsEmptyArrayBeforeSeeding() throws Exception {
        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + signup()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories").isArray())
                .andExpect(jsonPath("$.data.categories").isEmpty());
    }

    @Test
    void rejectsMissingTokenThroughRealSecurityFilter() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    void preservesCategoryRowsAndProductReferencesWhenSeedRunsAgain() throws Exception {
        seedSuccessfully();
        long categoryId = jdbcTemplate.queryForObject(
                "SELECT id FROM categories WHERE name = '숏패딩'", Long.class);
        jdbcTemplate.update("INSERT INTO advertisers (name) VALUES ('검증용 광고주')");
        long advertiserId = jdbcTemplate.queryForObject("SELECT id FROM advertisers", Long.class);
        jdbcTemplate.update("""
                INSERT INTO products
                    (category_id, advertiser_id, name, price, summary, features, description)
                VALUES (?, ?, '검증용 상품', 10000, '검증용 소개', JSON_ARRAY(), '검증용 설명')
                """, categoryId, advertiserId);
        List<Map<String, Object>> categoriesBefore = categorySnapshot();
        List<Map<String, Object>> productsBefore = jdbcTemplate.queryForList("SELECT * FROM products");

        seedSuccessfully();

        assertEquals(categoriesBefore, categorySnapshot());
        assertEquals(productsBefore, jdbcTemplate.queryForList("SELECT * FROM products"));
        assertSeedCounts();
    }

    @Test
    void fillsEmptyArraysWithoutChangingExistingIds() throws Exception {
        seedSuccessfully();
        var idsBefore = jdbcTemplate.queryForList("SELECT id FROM categories ORDER BY id");
        jdbcTemplate.update("UPDATE categories SET classification_keywords = JSON_ARRAY()");
        jdbcTemplate.update("""
                UPDATE categories SET recommended_chips = JSON_ARRAY()
                WHERE name = '통학 백팩'
                """);

        seedSuccessfully();

        assertEquals(idsBefore, jdbcTemplate.queryForList("SELECT id FROM categories ORDER BY id"));
        assertSeedCounts();
        Category backpack = categoryRepository.findAllByOrderByIdAsc().stream()
                .filter(category -> category.getName().equals("통학 백팩"))
                .findFirst().orElseThrow();
        assertEquals(List.of("백팩", "책가방", "노트북 가방"), backpack.getClassificationKeywords());
        assertEquals(List.of(new RecommendedChip(MUST_HAVE, 1, "14인치 노트북 수납")),
                backpack.getRecommendedChips());
    }

    @Test
    void stopsWithoutOverwritingDifferentExistingJson() throws Exception {
        seedSuccessfully();
        jdbcTemplate.update("""
                UPDATE categories SET classification_keywords = JSON_ARRAY('다른 키워드')
                WHERE name = '독서등'
                """);
        var before = categorySnapshot();

        ExecResult result = executeSeed();

        assertNotEquals(0, result.getExitCode());
        assertTrue(result.getStderr().contains("Existing category JSON differs"));
        assertEquals(before, categorySnapshot());
    }

    @Test
    void stopsWithoutAddingRowsWhenDuplicateNamesExist() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES ('숏패딩', JSON_ARRAY(), JSON_ARRAY()),
                       ('숏패딩', JSON_ARRAY(), JSON_ARRAY())
                """);
        var before = categorySnapshot();

        ExecResult result = executeSeed();

        assertNotEquals(0, result.getExitCode());
        assertTrue(result.getStderr().contains("Duplicate category names"));
        assertEquals(before, categorySnapshot());
    }

    @Test
    void stopsWithoutMixingAnUnexpectedCategory() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO categories (name, recommended_chips, classification_keywords)
                VALUES ('겨울 아우터', JSON_ARRAY(), JSON_ARRAY())
                """);
        var before = categorySnapshot();

        ExecResult result = executeSeed();

        assertNotEquals(0, result.getExitCode());
        assertTrue(result.getStderr().contains("Unexpected category exists"));
        assertEquals(before, categorySnapshot());
    }

    private void assertSeedCounts() {
        assertEquals(4L, categoryRepository.count());
        assertEquals(22, jdbcTemplate.queryForObject(
                "SELECT SUM(JSON_LENGTH(recommended_chips)) FROM categories", Integer.class));
        assertEquals(15, jdbcTemplate.queryForObject(
                "SELECT SUM(JSON_LENGTH(classification_keywords)) FROM categories", Integer.class));
    }

    private List<Map<String, Object>> categorySnapshot() {
        return jdbcTemplate.queryForList("SELECT * FROM categories ORDER BY id");
    }

    private void seedSuccessfully() throws Exception {
        ExecResult result = executeSeed();
        assertEquals(0, result.getExitCode(), result.getStderr());
    }

    private ExecResult executeSeed() throws Exception {
        String script = new ClassPathResource("db/04_categories_seed.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertTrue(script.contains("USE nocknock;"));
        // DB 선택문만 컨테이너의 테스트 DB 이름으로 바꿉니다.
        script = script.replace("USE nocknock;", "USE " + MYSQL.getDatabaseName() + ";");
        MYSQL.copyFileToContainer(
                Transferable.of(script.getBytes(StandardCharsets.UTF_8)), SEED_PATH);

        // DELIMITER와 프로시저를 MySQL 클라이언트가 원래 방식으로 처리합니다.
        return MYSQL.execInContainer("sh", "-c",
                "MYSQL_PWD=\"$MYSQL_PASSWORD\" mysql --default-character-set=utf8mb4 "
                        + "--user=\"$MYSQL_USER\" --database=\"$MYSQL_DATABASE\" < " + SEED_PATH);
    }

    private String signup() throws Exception {
        String request = objectMapper.writeValueAsString(Map.of(
                "email", "category@example.com",
                "password", "Example123!"
        ));
        var result = mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("accessToken").asString();
    }
}
