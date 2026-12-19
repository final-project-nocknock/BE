package com.nocknock.domain.auth.controller;

import com.nocknock.domain.auth.entity.AuthToken;
import com.nocknock.domain.auth.repository.AuthTokenRepository;
import com.nocknock.domain.user.entity.User;
import com.nocknock.domain.user.entity.UserType;
import com.nocknock.domain.user.repository.UserRepository;
import com.nocknock.security.token.TokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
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
class AuthSignupIntegrationTest {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("nocknock_test");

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TokenProvider tokenProvider;

    @MockitoSpyBean
    private UserRepository userRepository;

    @MockitoSpyBean
    private AuthTokenRepository authTokenRepository;

    @BeforeEach
    void clearTestDatabase() {
        authTokenRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
    }

    @Test
    void storesMemberAndTokenHashInMySql() throws Exception {
        String password = "Example123!";
        var result = signup("  USER@example.com  ", password)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist())
                .andReturn();

        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data");
        String rawToken = data.path("accessToken").asString();
        User user = userRepository.findAll().getFirst();
        AuthToken token = authTokenRepository.findAll().getFirst();

        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
        assertEquals("user@example.com", user.getEmail());
        assertEquals(UserType.MEMBER, user.getUserType());
        assertTrue(passwordEncoder.matches(password, user.getPasswordHash()));
        assertNotEquals(password, user.getPasswordHash());
        assertNull(user.getOnboardingCompletedAt());
        assertEquals(user.getId().longValue(), data.path("user").path("userId").longValue());
        assertFalse(data.path("user").path("onboardingCompleted").asBoolean());

        assertEquals(tokenProvider.createTokenHash(rawToken), token.getTokenHash());
        assertNotEquals(rawToken, token.getTokenHash());
        assertEquals(user.getId(), token.getUser().getId());
        assertNull(token.getRevokedAt());
        assertEquals("Bearer", data.path("tokenType").asString());
        assertEquals(2_592_000L, data.path("expiresIn").longValue());
        assertEquals(
                LocalDateTime.ofInstant(
                        Instant.parse(data.path("expiresAt").asString()), ZoneOffset.UTC
                ),
                token.getExpiresAt()
        );
    }

    @Test
    void rejectsDuplicateEmailWithoutCreatingAnotherToken() throws Exception {
        signup("  USER@example.com  ", "Example123!")
                .andExpect(status().isOk());

        signup("user@example.com", "OtherPassword123!")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUTH409"));

        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
    }

    @Test
    void translatesRealMySqlUniqueViolationToConflict() throws Exception {
        signup("user@example.com", "Example123!")
                .andExpect(status().isOk());

        // 사전 조회가 중복을 발견하지 못한 상황만 재현합니다.
        // 실제 INSERT와 UNIQUE 제약 검사는 MySQL에서 수행합니다.
        doReturn(false).when(userRepository).existsByEmail("user@example.com");

        signup("user@example.com", "OtherPassword123!")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUTH409"));

        assertEquals(1L, userRepository.count());
        assertEquals(1L, authTokenRepository.count());
    }

    @Test
    void rollsBackUserWhenTokenSavingFails() throws Exception {
        doAnswer(invocation -> {
            assertEquals(1L, userRepository.count());
            throw new DataIntegrityViolationException("통합 테스트용 토큰 저장 실패");
        }).when(authTokenRepository).save(any(AuthToken.class));

        signup("user@example.com", "Example123!")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COMMON500"));

        verify(userRepository).saveAndFlush(any(User.class));
        assertEquals(0L, userRepository.count());
        assertEquals(0L, authTokenRepository.count());
    }

    private ResultActions signup(String email, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password
        ));

        return mockMvc.perform(post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}