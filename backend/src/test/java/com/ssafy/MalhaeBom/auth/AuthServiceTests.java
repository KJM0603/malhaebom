package com.ssafy.MalhaeBom.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.ssafy.MalhaeBom.auth.dto.TokenResponse;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;

class AuthServiceTests {

  private final KakaoOAuthClient kakaoOAuthClient = mock(KakaoOAuthClient.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final JwtEncoder jwtEncoder = mock(JwtEncoder.class);
  private AuthService authService;

  @BeforeEach
  void setUp() {
    AuthProperties properties =
        new AuthProperties(
            new AuthProperties.Jwt("test-secret-at-least-32-bytes-long", "test", 1800),
            1209600,
            new AuthProperties.Kakao("client", "", "redirect", "token", "user"));
    authService = new AuthService(kakaoOAuthClient, userRepository, jwtEncoder, properties);
    Jwt jwt = mock(Jwt.class);
    given(jwt.getTokenValue()).willReturn("access-token");
    given(jwtEncoder.encode(any())).willReturn(jwt);
    given(userRepository.save(any(User.class))).willAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void createsNewKakaoUserAndStoresOnlyRefreshTokenHash() {
    given(kakaoOAuthClient.fetchUser("code"))
        .willReturn(
            new KakaoOAuthClient.KakaoUser(
                1234L,
                new KakaoOAuthClient.KakaoAccount(
                    "user@example.com", new KakaoOAuthClient.KakaoProfile(" 카카오닉네임 "))));
    given(userRepository.findByKakaoId(1234L)).willReturn(Optional.empty());
    given(userRepository.existsById(any())).willReturn(false);

    TokenResponse response = authService.login("code");

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).save(userCaptor.capture());
    User user = userCaptor.getValue();
    assertThat(user.getKakaoId()).isEqualTo(1234L);
    assertThat(user.getEmail()).isEqualTo("user@example.com");
    assertThat(user.getRefreshTokenHash()).isNotEqualTo(response.refreshToken());
    assertThat(user.getRefreshTokenExpiresAt()).isAfter(LocalDateTime.now());
    assertThat(response.accessToken()).isEqualTo("access-token");
    assertThat(response.onboardingCompleted()).isFalse();
    assertThat(response.suggestedName()).isEqualTo("카카오닉네임");
  }

  @Test
  void createsNewUserWhenWithdrawnKakaoUserLogsInAgain() {
    User legacyWithdrawnUser = mock(User.class);
    given(legacyWithdrawnUser.isWithdrawn()).willReturn(true);
    given(legacyWithdrawnUser.getId()).willReturn(1L);
    given(kakaoOAuthClient.fetchUser("code"))
        .willReturn(
            new KakaoOAuthClient.KakaoUser(
                1234L,
                new KakaoOAuthClient.KakaoAccount(
                    "user@example.com", new KakaoOAuthClient.KakaoProfile("닉네임"))));
    given(userRepository.findByKakaoId(1234L)).willReturn(Optional.of(legacyWithdrawnUser));
    given(userRepository.existsById(any())).willReturn(false);

    TokenResponse response = authService.login("code");

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(legacyWithdrawnUser).disconnectKakaoIdentity();
    verify(userRepository).flush();
    verify(userRepository).save(userCaptor.capture());
    User recreatedUser = userCaptor.getValue();
    assertThat(recreatedUser.getId()).isNotEqualTo(legacyWithdrawnUser.getId());
    assertThat(recreatedUser.getKakaoId()).isEqualTo(1234L);
    assertThat(recreatedUser.isOnboardingCompleted()).isFalse();
    assertThat(response.onboardingCompleted()).isFalse();
  }

  @Test
  void updatesExistingPlaceholderEmailFromKakaoConsent() {
    User user = new User(1L, 1234L, "kakao-1234@users.invalid");
    given(kakaoOAuthClient.fetchUser("code"))
        .willReturn(
            new KakaoOAuthClient.KakaoUser(
                1234L,
                new KakaoOAuthClient.KakaoAccount(
                    "consented@example.com", new KakaoOAuthClient.KakaoProfile("닉네임"))));
    given(userRepository.findByKakaoId(1234L)).willReturn(Optional.of(user));

    authService.login("code");

    assertThat(user.getEmail()).isEqualTo("consented@example.com");
  }

  @Test
  void logoutClearsStoredRefreshToken() {
    User user = new User(1L, 1234L, "user@example.com");
    user.updateRefreshToken("hash", LocalDateTime.now().plusDays(1));
    given(userRepository.findById(1L)).willReturn(Optional.of(user));

    authService.logout(1L);

    assertThat(user.getRefreshTokenHash()).isNull();
    assertThat(user.getRefreshTokenExpiresAt()).isNull();
  }
}
