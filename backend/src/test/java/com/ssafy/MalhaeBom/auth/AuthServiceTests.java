package com.ssafy.MalhaeBom.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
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

  /**
   * user_id 는 JSON 숫자로 클라이언트에 내려간 뒤 조회 파라미터로 되돌아온다. 브라우저가 double 로
   * 파싱하므로 Number.MAX_SAFE_INTEGER 를 넘는 값을 채번하면 왕복 과정에서 반올림되어 다른 행을
   * 가리키고, 교사의 학생 상세 조회 같은 요청이 404 로 실패한다. 채번 상한을 여기서 고정한다.
   */
  @Test
  void assignsUserIdWithinJavaScriptSafeIntegerRange() {
    given(userRepository.existsById(any())).willReturn(false);

    // 난수 채번이라 한 번만 뽑으면 우연히 통과할 수 있다. 상한을 실제로 좁혔는지 보려면 반복해야 한다.
    for (int attempt = 0; attempt < 500; attempt++) {
      long kakaoId = 1_000L + attempt;
      given(kakaoOAuthClient.fetchUser("code-" + attempt))
          .willReturn(
              new KakaoOAuthClient.KakaoUser(
                  kakaoId,
                  new KakaoOAuthClient.KakaoAccount(
                      "user@example.com", new KakaoOAuthClient.KakaoProfile("닉네임"))));
      given(userRepository.findByKakaoId(kakaoId)).willReturn(Optional.empty());

      authService.login("code-" + attempt);
    }

    ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
    verify(userRepository, times(500)).save(userCaptor.capture());
    assertThat(userCaptor.getAllValues())
        .extracting(User::getId)
        .allSatisfy(
            id ->
                assertThat(id)
                    .isGreaterThan(0L)
                    .isLessThanOrEqualTo(AuthService.MAX_USER_ID_EXCLUSIVE));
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
