package com.ssafy.MalhaeBom.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.common.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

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
        handler.handleUnexpectedException(
            new IllegalStateException("sensitive detail"), new MockHttpServletRequest());

    assertThat(response.getStatusCode()).isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR.status());
    assertThat(response.getBody()).isNotNull();
    assertThat(response.getBody().error().message())
        .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR.message());
  }

  @Test
  void unexpectedExceptionOnStreamEndpointDropsPresetContentType() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(
        HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE,
        java.util.Set.of(MediaType.TEXT_EVENT_STREAM));

    handler.handleUnexpectedException(new IllegalStateException("boom"), request);

    assertThat(request.getAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE)).isNull();
  }
}
