package com.ssafy.MalhaeBom.auth;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
public class AuthenticatedCurrentUserProvider
    implements CurrentUserIdProvider, CurrentUserIdentityProvider {

  private final UserRepository userRepository;

  public AuthenticatedCurrentUserProvider(UserRepository userRepository) {
    this.userRepository = userRepository;
  }

  @Override
  public Long currentUserId() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
    try {
      return Long.valueOf(jwt.getSubject());
    } catch (NumberFormatException exception) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }
  }

  @Override
  public CurrentUserIdentity currentUserIdentity() {
    User user =
        userRepository
            .findById(currentUserId())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    return new CurrentUserIdentity(user.getId(), user.getKakaoId(), user.getEmail());
  }
}
