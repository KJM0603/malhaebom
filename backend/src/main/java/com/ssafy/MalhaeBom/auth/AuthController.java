package com.ssafy.MalhaeBom.auth;

import com.ssafy.MalhaeBom.auth.dto.KakaoLoginRequest;
import com.ssafy.MalhaeBom.auth.dto.RefreshTokenRequest;
import com.ssafy.MalhaeBom.auth.dto.TokenResponse;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
public class AuthController {

  private final AuthService authService;
  private final CurrentUserIdProvider currentUserIdProvider;

  public AuthController(AuthService authService, CurrentUserIdProvider currentUserIdProvider) {
    this.authService = authService;
    this.currentUserIdProvider = currentUserIdProvider;
  }

  @PostMapping("/kakao/login")
  public TokenResponse login(@Valid @RequestBody KakaoLoginRequest request) {
    return authService.login(request.authorizationCode());
  }

  @PostMapping("/refresh")
  public TokenResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
    return authService.refresh(request.refreshToken());
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout() {
    authService.logout(currentUserIdProvider.currentUserId());
  }
}
