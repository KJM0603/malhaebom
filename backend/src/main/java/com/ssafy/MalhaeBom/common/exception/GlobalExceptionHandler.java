package com.ssafy.MalhaeBom.common.exception;

import com.ssafy.MalhaeBom.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.HandlerMapping;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException exception) {
    ErrorCode errorCode = exception.errorCode();
    return createResponse(errorCode, exception.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ApiResponse<Void>> handleValidationException(
      MethodArgumentNotValidException exception) {
    String message =
        exception.getBindingResult().getFieldErrors().stream()
            .findFirst()
            .map(error -> error.getField() + ": " + error.getDefaultMessage())
            .orElse(ErrorCode.INVALID_REQUEST.message());
    return createResponse(ErrorCode.INVALID_REQUEST, message);
  }

  /**
   * SSE처럼 오래 열려 있는 응답에서 클라이언트가 먼저 연결을 끊으면 서블릿 컨테이너가 오류를 통보한다.
   * 돌려줄 상대가 이미 사라졌으므로 서버 오류로 올리지 않고 흘려 보낸다.
   */
  @ExceptionHandler(AsyncRequestNotUsableException.class)
  public void handleDisconnectedClient(AsyncRequestNotUsableException exception) {
    log.debug("클라이언트 연결이 끊어져 응답을 쓸 수 없다", exception);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(
      Exception exception, HttpServletRequest request) {
    log.error("Unhandled exception", exception);
    // 핸들러가 지정한 produces(예: text/event-stream)가 남아 있으면 JSON 오류 본문을 쓸 컨버터가 없어
    // 예외 처리 자체가 실패한다. 오류 응답은 콘텐트 협상에 다시 맡긴다.
    request.removeAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE);
    return createResponse(
        ErrorCode.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_SERVER_ERROR.message());
  }

  private ResponseEntity<ApiResponse<Void>> createResponse(ErrorCode errorCode, String message) {
    return ResponseEntity.status(errorCode.status())
        .body(ApiResponse.failure(errorCode.name(), message));
  }
}
