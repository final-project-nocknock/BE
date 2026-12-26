package com.nocknock.global.config;

import com.nocknock.domain.auth.service.AuthService;
import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.knock.service.KnockAdmitService;
import com.nocknock.domain.knock.service.KnockDetailService;
import com.nocknock.domain.knock.service.KnockQueryService;
import com.nocknock.domain.knock.service.KnockReturnService;
import com.nocknock.domain.user.service.UserService;
import com.nocknock.domain.category.service.CategoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("prod")
@SpringBootTest(classes = SwaggerDocumentationTest.TestApplication.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class SwaggerProductionTest {

    @Autowired
    private MockMvc mockMvc;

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
    void disablesSwaggerUiAndApiDocsEvenForAuthenticatedRequests() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html").with(user("swagger-test")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v3/api-docs").with(user("swagger-test")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/v3/api-docs.yaml").with(user("swagger-test")))
                .andExpect(status().isNotFound());
    }
}
