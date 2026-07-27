package com.ssafy.MalhaeBom.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApiResponseTests {

    @Test
    void successResponseContainsData() {
        ApiResponse<String> response = ApiResponse.success("ok");

        assertThat(response.success()).isTrue();
        assertThat(response.data()).isEqualTo("ok");
        assertThat(response.error()).isNull();
    }

    @Test
    void failureResponseContainsError() {
        ApiResponse<Void> response = ApiResponse.failure("INVALID_REQUEST", "잘못된 요청");

        assertThat(response.success()).isFalse();
        assertThat(response.data()).isNull();
        assertThat(response.error()).isEqualTo(new ApiError("INVALID_REQUEST", "잘못된 요청"));
    }
}
