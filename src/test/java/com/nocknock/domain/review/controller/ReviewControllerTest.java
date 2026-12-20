package com.nocknock.domain.review.controller;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.review.entity.Review;
import com.nocknock.domain.review.exception.ReviewErrorCode;
import com.nocknock.domain.review.service.ReviewRequestService;
import com.nocknock.domain.review.service.ReviewRequestService.AcceptedReview;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.security.Principal;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReviewController.class)
@ContextConfiguration(classes = {
        ReviewController.class, SecurityConfig.class,
        GlobalExceptionHandler.class, CorsConfig.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ReviewControllerTest {

    private static final String PATH = "/api/v1/needs/{needId}/reviews";
    private static final long NEED_ID = 1L;
    private static final long USER_ID = 7L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private ReviewRequestService reviewRequestService;

    @Test
    void acceptsReviewWithoutBodyUsingTheAuthenticatedUserId() throws Exception {
        when(reviewRequestService.requestReview(NEED_ID, USER_ID))
                .thenReturn(new AcceptedReview(NEED_ID, 2L, Review.Status.PROCESSING));

        mockMvc.perform(post(PATH, NEED_ID).with(authenticatedAs("7")).param("userId", "99"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON202"))
                .andExpect(jsonPath("$.message").value("심사 요청이 접수되었습니다."))
                .andExpect(jsonPath("$.data.needId").value(1))
                .andExpect(jsonPath("$.data.reviewId").value(2))
                .andExpect(jsonPath("$.data.status").value("PROCESSING"));

        verify(reviewRequestService).requestReview(NEED_ID, USER_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "not-a-number", "9223372036854775808"})
    void rejectsAnInvalidNeedId(String needId) throws Exception {
        var response = mockMvc.perform(post(PATH, needId).with(authenticatedAs("7")));

        assertError(response, 400, "COMMON400", "잘못된 요청입니다.");
        verifyNoInteractions(reviewRequestService);
    }

    @Test
    void rejectsRequestsWithoutAnAuthenticatedUser() throws Exception {
        assertError(mockMvc.perform(post(PATH, NEED_ID)), 401, "COMMON401", "인증이 필요합니다.");
        assertError(mockMvc.perform(post(PATH, NEED_ID).header(HttpHeaders.AUTHORIZATION, "Bearer invalid")),
                401, "COMMON401", "인증이 필요합니다.");
        verifyNoInteractions(reviewRequestService);
    }

    @Test
    void rejectsAPrincipalWithoutAUserId() throws Exception {
        assertError(mockMvc.perform(post(PATH, NEED_ID).with(authenticatedAs("guest"))),
                401, "COMMON401", "인증이 필요합니다.");
        verifyNoInteractions(reviewRequestService);
    }

    @ParameterizedTest
    @CsvSource({
            "NEED_NOT_FOUND, 404, NEED404, 해당 의뢰를 찾을 수 없습니다.",
            "CRITERIA_NOT_FOUND, 404, CRITERIA404, 설정된 기준을 찾을 수 없습니다.",
            "NEED_CLOSED, 409, NEED409, 종료된 의뢰는 심사할 수 없습니다.",
            "REVIEW_IN_PROGRESS, 409, REVIEW409, 이미 진행 중인 심사가 있습니다."
    })
    void returnsDocumentedDomainErrors(
            ReviewErrorCode error, int expectedStatus, String expectedCode, String expectedMessage
    ) throws Exception {
        when(reviewRequestService.requestReview(NEED_ID, USER_ID)).thenThrow(new CustomException(error));

        assertError(mockMvc.perform(post(PATH, NEED_ID).with(authenticatedAs("7"))),
                expectedStatus, expectedCode, expectedMessage);
    }

    @Test
    void returnsGenericErrorWhenAcceptanceFailsUnexpectedly() throws Exception {
        when(reviewRequestService.requestReview(NEED_ID, USER_ID)).thenThrow(new IllegalStateException("test failure"));

        assertError(mockMvc.perform(post(PATH, NEED_ID).with(authenticatedAs("7"))),
                500, "COMMON500", "서버 내부 오류가 발생했습니다.");
    }

    private static RequestPostProcessor authenticatedAs(String userId) {
        Principal principal = () -> userId;
        return authentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    }

    private static void assertError(ResultActions response, int httpStatus, String code, String message) throws Exception {
        response.andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }
}
