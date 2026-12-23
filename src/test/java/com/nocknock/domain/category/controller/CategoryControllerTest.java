package com.nocknock.domain.category.controller;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.category.dto.response.CategoryListResponse;
import com.nocknock.domain.category.dto.response.CategoryResponse;
import com.nocknock.domain.category.dto.response.CategoryResponse.RecommendedChipResponse;
import com.nocknock.domain.category.service.CategoryService;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.nocknock.domain.category.entity.Category.ChipType.MUST_HAVE;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CategoryController.class)
@ContextConfiguration(classes = {
        CategoryController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class CategoryControllerTest {

    private static final String PATH = "/api/v1/categories";
    private static final String TOKEN = "A".repeat(43);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private CategoryService categoryService;

    @Test
    void returnsPublicCategoryFieldsForAuthenticatedUser() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(categoryService.getCategories()).thenReturn(new CategoryListResponse(List.of(
                new CategoryResponse(7L, "숏패딩", List.of(
                        new RecommendedChipResponse(MUST_HAVE, 1, "거위털 충전재")
                ))
        )));

        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.data.categories[0].categoryId").value(7))
                .andExpect(jsonPath("$.data.categories[0].name").value("숏패딩"))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[0].type")
                        .value("MUST_HAVE"))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[0].order").value(1))
                .andExpect(jsonPath("$.data.categories[0].recommendedChips[0].content")
                        .value("거위털 충전재"))
                .andExpect(jsonPath("$.data.categories[0].classificationKeywords").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].classification_keywords").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$.data.categories[0].updatedAt").doesNotExist());
    }

    @Test
    void returnsEmptyArrayWhenNoCategoriesExist() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(categoryService.getCategories()).thenReturn(new CategoryListResponse(List.of()));

        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories").isArray())
                .andExpect(jsonPath("$.data.categories").isEmpty());
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, categoryService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer invalid", "Basic invalid"})
    void rejectsMalformedAuthorization(String authorization) throws Exception {
        mockMvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(authTokenService, categoryService);
    }

    @Test
    void rejectsTokenThatFailsValidation() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN))
                .thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));

        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(categoryService);
    }

    @Test
    void hidesInternalDetailsWhenServiceFails() throws Exception {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(42L);
        when(categoryService.getCategories())
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));

        mockMvc.perform(get(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("COMMON500"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }
}