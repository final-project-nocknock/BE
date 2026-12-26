package com.nocknock.domain.need.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GeminiClassificationClientTest {

    private final JsonMapper mapper =
            JsonMapper.builder().build();

    private final HttpClient http =
            mock(HttpClient.class);

    private final List<GeminiClassificationClient.CategoryOption> categories =
            List.of(
                    new GeminiClassificationClient.CategoryOption(
                            11,
                            "숏패딩"
                    )
            );

    @Test
    void parsesSupportedAndNormalUnsupportedResults() {
        respond("{\"categoryId\":11}", 200);

        assertEquals(
                Optional.of(11L),
                client(Duration.ofSeconds(1))
                        .classify("숏패딩", categories)
        );

        respond("{\"categoryId\":null}", 200);

        assertEquals(
                Optional.empty(),
                client(Duration.ofSeconds(1))
                        .classify("운동화", categories)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"categoryId\":999}",
            "{\"categoryId\":\"11\"}",
            "{\"categoryId\":1.5}",
            "invalid-json"
    })
    void rejectsMalformedOrUnlistedCategory(String json) {
        respond(json, 200);

        assertThrows(
                IllegalStateException.class,
                () -> client(Duration.ofSeconds(1))
                        .classify("숏패딩", categories)
        );
    }

    @Test
    void rejectsHttpFailure() {
        respond("{\"categoryId\":11}", 503);

        assertThrows(
                IllegalStateException.class,
                () -> client(Duration.ofSeconds(1))
                        .classify("숏패딩", categories)
        );
    }

    @Test
    void cancelsTimedOutRequest() {
        var future =
                new CompletableFuture<HttpResponse<String>>();

        doReturn(future)
                .when(http)
                .sendAsync(
                        any(HttpRequest.class),
                        any(HttpResponse.BodyHandler.class)
                );

        assertThrows(
                IllegalStateException.class,
                () -> client(Duration.ofMillis(20))
                        .classify("숏패딩", categories)
        );

        assertTrue(future.isCancelled());
    }

    @SuppressWarnings("unchecked")
    private void respond(
            String json,
            int status
    ) {
        HttpResponse<String> response =
                mock(HttpResponse.class);

        when(response.statusCode())
                .thenReturn(status);

        when(response.body()).thenReturn(
                mapper.writeValueAsString(
                        Map.of(
                                "candidates",
                                List.of(
                                        Map.of(
                                                "finishReason", "STOP",
                                                "content", Map.of(
                                                        "parts",
                                                        List.of(
                                                                Map.of("text", json)
                                                        )
                                                )
                                        )
                                )
                        )
                )
        );

        doReturn(
                CompletableFuture.completedFuture(response)
        ).when(http).sendAsync(
                any(HttpRequest.class),
                any(HttpResponse.BodyHandler.class)
        );
    }

    private GeminiClassificationClient client(
            Duration timeout
    ) {
        return new GeminiClassificationClient(
                mapper,
                http,
                URI.create("https://example.invalid/classify"),
                "test-key",
                timeout
        );
    }
}