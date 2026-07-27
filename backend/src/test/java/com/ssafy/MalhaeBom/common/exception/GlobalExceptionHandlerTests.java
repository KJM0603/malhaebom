package com.ssafy.MalhaeBom.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class GlobalExceptionHandlerTests {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void businessExceptionUsesDefinedStatusAndCode() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleBusinessException(new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        assertThat(response.getStatusCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND.status());
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    @Test
    void unexpectedExceptionDoesNotExposeInternalMessage() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleUnexpectedException(new IllegalStateException("sensitive detail"));

        assertThat(response.getStatusCode()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR.status());
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().message())
                .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR.message());
    }
}
