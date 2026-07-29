package com.ssafy.MalhaeBom.auth;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "true", matchIfMissing = true)
public class DummyCurrentUserIdProvider
    implements CurrentUserIdProvider, CurrentUserIdentityProvider {

  public static final String USER_ID_HEADER = "X-Dummy-User-Id";

  private final HttpServletRequest request;

  public DummyCurrentUserIdProvider(HttpServletRequest request) {
    this.request = request;
  }

  @Override
  public Long currentUserId() {
    String value = request.getHeader(USER_ID_HEADER);
    if (value == null || value.isBlank()) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    try {
      return Long.valueOf(value);
    } catch (NumberFormatException exception) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
  }

  @Override
  public CurrentUserIdentity currentUserIdentity() {
    Long userId = currentUserId();
    return new CurrentUserIdentity(
        userId, 9_000_000_000L + userId, "dummy-" + userId + "@example.com");
  }
}
