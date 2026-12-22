package com.nocknock.global.config;

import com.nocknock.domain.auth.controller.AuthController;
import com.nocknock.domain.auth.service.AuthService;
import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.knock.controller.KnockController;
import com.nocknock.domain.knock.service.KnockAdmitService;
import com.nocknock.domain.knock.service.KnockDetailService;
import com.nocknock.domain.knock.service.KnockQueryService;
import com.nocknock.domain.knock.service.KnockReturnService;
import com.nocknock.domain.user.controller.UserController;
import com.nocknock.domain.user.service.UserService;
import com.nocknock.global.exception.GlobalExceptionHandler;
import com.nocknock.domain.category.service.CategoryService;
import com.nocknock.domain.category.controller.CategoryController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("dev")
@SpringBootTest(classes = SwaggerDocumentationTest.TestApplication.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class SwaggerDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private KnockQueryService knockQueryService;

    @MockitoBean
    private KnockDetailService knockDetailService;

    @MockitoBean
    private KnockAdmitService knockAdmitService;

    @MockitoBean
    private KnockReturnService knockReturnService;

    @MockitoBean
    private CategoryService categoryService;

    @Test
    void documentsBearerAuthenticationOnlyForProtectedOperation() throws Exception {
        var result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andReturn();
        JsonNode document = objectMapper.readTree(result.getResponse().getContentAsString());

        JsonNode scheme = document.path("components").path("securitySchemes").path("bearerAuth");
        assertEquals("http", scheme.path("type").asString());
        assertEquals("bearer", scheme.path("scheme").asString());
        assertTrue(scheme.path("bearerFormat").isMissingNode());

        JsonNode me = document.path("paths").path("/api/v1/users/me").path("get");
        assertTrue(me.path("security").path(0).path("bearerAuth").isArray());
        JsonNode parameters = me.path("parameters");
        assertTrue(parameters.isMissingNode() || parameters.isEmpty());
        JsonNode onboarding = document.path("paths")
                .path("/api/v1/users/me/onboarding")
                .path("patch");

        assertEquals(
                "온보딩 완료",
                onboarding.path("summary").asString()
        );

        assertTrue(
                onboarding.path("security")
                        .path(0)
                        .path("bearerAuth")
                        .isArray()
        );

        JsonNode onboardingParameters = onboarding.path("parameters");

        assertTrue(
                onboardingParameters.isMissingNode()
                        || onboardingParameters.isEmpty()
        );

        assertTrue(onboarding.path("requestBody").isMissingNode());
        JsonNode signupSecurity = document.path("paths").path("/api/v1/auth/signup")
                .path("post").path("security");
        assertTrue(signupSecurity.isMissingNode() || signupSecurity.isEmpty());
        JsonNode login = document.path("paths")
                .path("/api/v1/auth/login")
                .path("post");

        assertEquals("로그인", login.path("summary").asString());
        assertTrue(
                login.path("security").isMissingNode()
                        || login.path("security").isEmpty()
        );
        assertTrue(document.path("security").isMissingNode() || document.path("security").isEmpty());

        JsonNode logout = document.path("paths")
                .path("/api/v1/auth/logout")
                .path("post");

        assertEquals("로그아웃", logout.path("summary").asString());

        assertTrue(
                logout.path("security")
                        .path(0)
                        .path("bearerAuth")
                        .isArray()
        );

        JsonNode logoutParameters = logout.path("parameters");

        assertTrue(
                logoutParameters.isMissingNode()
                        || logoutParameters.isEmpty()
        );
    }


    @Test
    void allowsSwaggerUiAndConfigurationWithoutAuthenticationInDev() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
    }

    @Test
    void documentsProtectedKnockEndpointsWithOnlyTheirPublicParameters() throws Exception {
        var result = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        JsonNode paths = objectMapper.readTree(result.getResponse().getContentAsString()).path("paths");
        JsonNode list = paths.path("/api/v1/knocks").path("get");
        JsonNode detail = paths.path("/api/v1/knocks/{knockId}").path("get");
        JsonNode reviewId = list.path("parameters").path(0);
        JsonNode knockId = detail.path("parameters").path(0);

        assertTrue(list.path("security").path(0).path("bearerAuth").isArray());
        assertTrue(detail.path("security").path(0).path("bearerAuth").isArray());
        assertEquals(1, list.path("parameters").size());
        assertEquals("reviewId", reviewId.path("name").asString());
        assertEquals("query", reviewId.path("in").asString());
        assertFalse(reviewId.path("required").asBoolean());
        assertEquals("int64", reviewId.path("schema").path("format").asString());
        assertEquals(1, detail.path("parameters").size());
        assertEquals("knockId", knockId.path("name").asString());
        assertEquals("path", knockId.path("in").asString());
        assertTrue(knockId.path("required").asBoolean());
        assertTrue(detail.path("responses").has("404"));
    }

    @Test
    void documentsKnockAdmitAsAProtectedPostWithoutARequestBody() throws Exception {
        var result = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        JsonNode admit = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("paths").path("/api/v1/knocks/{knockId}/admit").path("post");
        JsonNode parameter = admit.path("parameters").path(0);
        JsonNode responses = admit.path("responses");

        assertTrue(admit.path("security").path(0).path("bearerAuth").isArray());
        assertFalse(admit.has("requestBody"));
        assertEquals(1, admit.path("parameters").size());
        assertEquals("knockId", parameter.path("name").asString());
        assertEquals("path", parameter.path("in").asString());
        assertTrue(parameter.path("required").asBoolean());
        assertTrue(responses.has("200"));
        assertTrue(responses.has("400"));
        assertTrue(responses.has("401"));
        assertTrue(responses.has("404"));
        assertTrue(responses.has("409"));
        assertTrue(responses.has("500"));
    }

    @Test
    void documentsKnockReturnAsAProtectedPostWithAJsonRequestBody() throws Exception {
        var result = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        JsonNode document = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode operation = document.path("paths").path("/api/v1/knocks/{knockId}/return").path("post");
        JsonNode requestBody = operation.path("requestBody");
        JsonNode responses = operation.path("responses");

        assertTrue(operation.path("security").path(0).path("bearerAuth").isArray());
        assertEquals(1, operation.path("parameters").size());
        assertEquals("knockId", operation.path("parameters").path(0).path("name").asString());
        assertTrue(requestBody.path("required").asBoolean());
        assertTrue(requestBody.path("content").has("application/json"));
        var schemas = document.path("components").path("schemas");
        var requestSchema = schemas.path("KnockReturnRequest");
        assertEquals("reasons", requestSchema.path("required").path(0).asString());
        assertEquals(50, requestSchema.path("properties").path("memo").path("maxLength").asInt());
        assertTrue(schemas.path("KnockReturnResponse").path("properties").has("budgetSuggestion"));
        assertTrue(schemas.path("KnockReturnResponse").path("properties").has("nextKnockId"));
        for (String code : new String[]{"200", "400", "401", "404", "409", "500"}) {
            assertTrue(responses.has(code));
        }
        assertTrue(responses.path("400").path("description").asString().contains("FEEDBACK400"));
    }

    @Test
    void documentsCategoryListWithBearerAuthentication() throws Exception {
        var result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode operation = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .path("paths")
                .path("/api/v1/categories")
                .path("get");

        assertEquals("품목 목록 조회", operation.path("summary").asString());

        assertTrue(
                operation.path("security")
                        .path(0)
                        .path("bearerAuth")
                        .isArray()
        );

        assertTrue(
                operation.path("parameters").isMissingNode()
                        || operation.path("parameters").isEmpty()
        );

        assertFalse(operation.has("requestBody"));
        assertTrue(operation.path("responses").has("200"));
        assertTrue(operation.path("responses").has("401"));
        assertTrue(operation.path("responses").has("500"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            DataJpaRepositoriesAutoConfiguration.class
    })
    @Import({
            SwaggerConfig.class, SecurityConfig.class, CorsConfig.class,
            AuthController.class, UserController.class, KnockController.class, CategoryController.class, GlobalExceptionHandler.class
    })
    static class TestApplication {
    }
}
