package com.ssafy.MalhaeBom.common.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;

class ApiResponseBodyAdviceTests {

    private final ApiResponseBodyAdvice advice = new ApiResponseBodyAdvice();

    @Test
    void wrapsControllerResponse() {
        Map<String, String> body = Map.of("message", "ok");

        Object result = advice.beforeBodyWrite(
                body,
                null,
                MediaType.APPLICATION_JSON,
                null,
                request("/api/groups"),
                null);

        assertThat(result).isEqualTo(ApiResponse.success(body));
    }

    @Test
    void doesNotWrapSwaggerResponse() {
        Map<String, Object> body = Map.of("openapi", "3.0.0");

        Object result = advice.beforeBodyWrite(
                body,
                null,
                MediaType.APPLICATION_JSON,
                null,
                request("/api-docs"),
                null);

        assertThat(result).isSameAs(body);
    }

    @Test
    void doesNotWrapExistingApiResponse() {
        ApiResponse<String> body = ApiResponse.success("already wrapped");

        Object result = advice.beforeBodyWrite(
                body,
                null,
                MediaType.APPLICATION_JSON,
                null,
                request("/api/groups"),
                null);

        assertThat(result).isSameAs(body);
    }

    private ServerHttpRequest request(String path) {
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        when(request.getURI()).thenReturn(URI.create(path));
        return request;
    }
}
