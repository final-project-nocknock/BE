package com.nocknock.domain.knock.controller;

import com.nocknock.domain.auth.service.AuthTokenService;
import com.nocknock.domain.knock.dto.response.KnockAdmitResponse;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Check;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.Feature;
import com.nocknock.domain.knock.dto.response.KnockDetailResponse.ProductDetail;
import com.nocknock.domain.knock.dto.response.KnockListResponse;
import com.nocknock.domain.knock.dto.response.KnockListResponse.KnockSummary;
import com.nocknock.domain.knock.dto.response.KnockListResponse.ProductSummary;
import com.nocknock.domain.knock.entity.Knock;
import com.nocknock.domain.knock.exception.KnockErrorCode;
import com.nocknock.domain.knock.service.KnockAdmitService;
import com.nocknock.domain.knock.service.KnockDetailService;
import com.nocknock.domain.knock.service.KnockQueryService;
import com.nocknock.global.config.CorsConfig;
import com.nocknock.global.config.SecurityConfig;
import com.nocknock.global.exception.CustomException;
import com.nocknock.global.exception.GlobalErrorCode;
import com.nocknock.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(KnockController.class)
@ContextConfiguration(classes = {
        KnockController.class, SecurityConfig.class, CorsConfig.class, GlobalExceptionHandler.class
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class KnockControllerTest {

    private static final String PATH = "/api/v1/knocks";
    private static final String TOKEN = "A".repeat(43);
    private static final long USER_ID = 7L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthTokenService authTokenService;

    @MockitoBean
    private KnockQueryService knockQueryService;

    @MockitoBean
    private KnockDetailService knockDetailService;

    @MockitoBean
    private KnockAdmitService knockAdmitService;

    @Test
    void returnsRequestedReviewForTheAuthenticatedUser() throws Exception {
        var product = new ProductSummary("하프문 후드 다운", "오브넬", 198_000, null);
        when(knockQueryService.getUndecidedKnocks(USER_ID, 2L))
                .thenReturn(new KnockListResponse(1, List.of(new KnockSummary(1L, 3L, 2L, product))));

        assertSuccess(mockMvc.perform(authenticatedGet(PATH).param("reviewId", "2").param("userId", "99")))
                .andExpect(jsonPath("$.data.totalCount").value(1))
                .andExpect(jsonPath("$.data.knocks[0].knockId").value(1))
                .andExpect(jsonPath("$.data.knocks[0].needId").value(3))
                .andExpect(jsonPath("$.data.knocks[0].reviewId").value(2))
                .andExpect(jsonPath("$.data.knocks[0].product.name").value("하프문 후드 다운"))
                .andExpect(jsonPath("$.data.knocks[0].product.advertiserName").value("오브넬"))
                .andExpect(jsonPath("$.data.knocks[0].product.price").value(198_000))
                .andExpect(jsonPath("$.data.knocks[0].product.imageUrl").value(nullValue()));
        verify(knockQueryService).getUndecidedKnocks(USER_ID, 2L);
    }

    @Test
    void returnsAnEmptyListWithoutAReviewFilter() throws Exception {
        when(knockQueryService.getUndecidedKnocks(USER_ID, null)).thenReturn(new KnockListResponse(0, List.of()));

        assertSuccess(mockMvc.perform(authenticatedGet(PATH)))
                .andExpect(jsonPath("$.data.totalCount").value(0))
                .andExpect(jsonPath("$.data.knocks").isEmpty());
        verify(knockQueryService).getUndecidedKnocks(USER_ID, null);
    }

    @Test
    void returnsOpenedStatusAndStoredChecksInDetail() throws Exception {
        var product = new ProductDetail("하프문 후드 다운", "오브넬", 198_000, "차콜", null,
                List.of(new Feature("색상", "차콜")));
        var checks = List.of(new Check("BUDGET", "21만 원 이하", "PASS", "198,000원"),
                new Check("MUST_HAVE", "발수", "UNKNOWN", null));
        when(knockDetailService.getKnock(USER_ID, 1L))
                .thenReturn(new KnockDetailResponse(1L, 3L, 2L, Knock.Status.OPENED, product, checks));

        assertSuccess(mockMvc.perform(authenticatedGet(PATH + "/1")))
                .andExpect(jsonPath("$.data.knockId").value(1))
                .andExpect(jsonPath("$.data.status").value("OPENED"))
                .andExpect(jsonPath("$.data.product.color").value("차콜"))
                .andExpect(jsonPath("$.data.product.features[0].name").value("색상"))
                .andExpect(jsonPath("$.data.product.features[0].value").value("차콜"))
                .andExpect(jsonPath("$.data.checks[0].conditionType").value("BUDGET"))
                .andExpect(jsonPath("$.data.checks[0].content").value("21만 원 이하"))
                .andExpect(jsonPath("$.data.checks[0].evidence").value("198,000원"))
                .andExpect(jsonPath("$.data.checks[1].result").value("UNKNOWN"))
                .andExpect(jsonPath("$.data.checks[1].evidence").value(nullValue()));
        verify(knockDetailService).getKnock(USER_ID, 1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "0", "abc", "9223372036854775808"})
    void rejectsInvalidReviewIds(String reviewId) throws Exception {
        assertError(mockMvc.perform(authenticatedGet(PATH).param("reviewId", reviewId)), 400, "COMMON400");
        verifyNoInteractions(knockQueryService, knockDetailService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "abc", "9223372036854775808"})
    void rejectsInvalidKnockIds(String knockId) throws Exception {
        assertError(mockMvc.perform(authenticatedGet(PATH + "/" + knockId)), 400, "COMMON400");
        verifyNoInteractions(knockQueryService, knockDetailService);
    }

    @ParameterizedTest
    @ValueSource(strings = {PATH, PATH + "/1"})
    void rejectsMissingAndInvalidBearerTokens(String path) throws Exception {
        assertError(mockMvc.perform(get(path)), 401, "COMMON401")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        when(authTokenService.getUserIdByToken(TOKEN)).thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));
        assertError(mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)),
                401, "COMMON401");
        verifyNoInteractions(knockQueryService, knockDetailService);
    }

    @Test
    void returnsNotFoundForAnUnavailableKnock() throws Exception {
        when(knockDetailService.getKnock(USER_ID, 1L)).thenThrow(new CustomException(KnockErrorCode.KNOCK_NOT_FOUND));

        assertError(mockMvc.perform(authenticatedGet(PATH + "/1")), 404, "KNOCK404")
                .andExpect(jsonPath("$.message").value("해당 지원서를 찾을 수 없습니다."));
    }

    @Test
    void returnsTheCommonErrorForUnexpectedFailures() throws Exception {
        when(knockQueryService.getUndecidedKnocks(USER_ID, null))
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));
        when(knockDetailService.getKnock(USER_ID, 1L))
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));

        assertError(mockMvc.perform(authenticatedGet(PATH)), 500, "COMMON500")
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
        assertError(mockMvc.perform(authenticatedGet(PATH + "/1")), 500, "COMMON500")
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }

    @Test
    void admitsTheAuthenticatedUsersKnockWithoutARequestBody() throws Exception {
        when(knockAdmitService.admit(USER_ID, 1L))
                .thenReturn(new KnockAdmitResponse(1L, Knock.Status.ADMITTED));

        assertSuccess(mockMvc.perform(authenticatedAdmit("1").param("userId", "99")))
                .andExpect(jsonPath("$.data.knockId").value(1))
                .andExpect(jsonPath("$.data.status").value("ADMITTED"));
        verify(knockAdmitService).admit(USER_ID, 1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0", "abc", "9223372036854775808"})
    void rejectsInvalidAdmitIds(String knockId) throws Exception {
        assertError(mockMvc.perform(authenticatedAdmit(knockId)), 400, "COMMON400");
        verifyNoInteractions(knockAdmitService);
    }

    @Test
    void rejectsAdmittingWithoutAValidBearerToken() throws Exception {
        String path = PATH + "/1/admit";
        assertError(mockMvc.perform(post(path)), 401, "COMMON401")
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        when(authTokenService.getUserIdByToken(TOKEN)).thenThrow(new CustomException(GlobalErrorCode.UNAUTHORIZED));
        assertError(mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)),
                401, "COMMON401");
        verifyNoInteractions(knockAdmitService);
    }

    @ParameterizedTest
    @CsvSource({
            "KNOCK_NOT_FOUND, 404, KNOCK404, 해당 지원서를 찾을 수 없습니다.",
            "KNOCK_CONFLICT, 409, KNOCK409, 현재 상태에서는 지원서를 처리할 수 없습니다."
    })
    void returnsTheDocumentedAdmitErrors(
            KnockErrorCode error, int httpStatus, String code, String message
    ) throws Exception {
        when(knockAdmitService.admit(USER_ID, 1L)).thenThrow(new CustomException(error));

        assertError(mockMvc.perform(authenticatedAdmit("1")), httpStatus, code)
                .andExpect(jsonPath("$.message").value(message));
    }

    @Test
    void returnsTheCommonErrorForUnexpectedAdmitFailures() throws Exception {
        when(knockAdmitService.admit(USER_ID, 1L))
                .thenThrow(new DataAccessResourceFailureException("테스트용 내부 DB 오류"));

        assertError(mockMvc.perform(authenticatedAdmit("1")), 500, "COMMON500")
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }

    private MockHttpServletRequestBuilder authenticatedGet(String path) {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(USER_ID);
        return get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
    }

    private MockHttpServletRequestBuilder authenticatedAdmit(String knockId) {
        when(authTokenService.getUserIdByToken(TOKEN)).thenReturn(USER_ID);
        return post(PATH + "/{knockId}/admit", knockId).header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
    }

    private ResultActions assertSuccess(ResultActions result) throws Exception {
        return result.andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("COMMON200"))
                .andExpect(jsonPath("$.message").value("요청이 성공적으로 처리되었습니다."));
    }

    private ResultActions assertError(ResultActions result, int statusCode, String code) throws Exception {
        return result.andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }
}
