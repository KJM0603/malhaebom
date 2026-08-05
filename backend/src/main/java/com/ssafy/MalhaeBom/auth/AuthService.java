package com.ssafy.MalhaeBom.auth;

import com.ssafy.MalhaeBom.auth.dto.TokenResponse;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
public class AuthService {

  /**
   * user_id 채번 상한(exclusive). JSON 숫자로 내려간 user_id 를 브라우저가 double 로 파싱하므로
   * JavaScript 의 Number.MAX_SAFE_INTEGER(2^53 - 1)를 넘으면 값이 반올림된다. 그러면 클라이언트가
   * 되돌려 보낸 user_id 가 실제 행과 달라져서 조회가 404 로 실패한다. 채번을 이 범위 안으로 제한해
   * user_id 가 왕복해도 정확히 보존되게 한다. 남은 공간이 2^53(약 9천조)이라 열거 위험은 없다.
   */
  static final long MAX_USER_ID_EXCLUSIVE = 9_007_199_254_740_991L;

  private final KakaoOAuthClient kakaoOAuthClient;
  private final UserRepository userRepository;
  private final JwtEncoder jwtEncoder;
  private final AuthProperties properties;
  private final SecureRandom secureRandom = new SecureRandom();
  private final Clock clock = Clock.systemUTC();

  public AuthService(
      KakaoOAuthClient kakaoOAuthClient,
      UserRepository userRepository,
      JwtEncoder jwtEncoder,
      AuthProperties properties) {
    this.kakaoOAuthClient = kakaoOAuthClient;
    this.userRepository = userRepository;
    this.jwtEncoder = jwtEncoder;
    this.properties = properties;
  }

  @Transactional
  public TokenResponse login(String authorizationCode) {
    KakaoOAuthClient.KakaoUser kakaoUser = kakaoOAuthClient.fetchUser(authorizationCode);
    if (kakaoUser.id() == null) {
      throw new BusinessException(ErrorCode.INVALID_AUTHORIZATION_CODE);
    }
    User user =
        userRepository
            .findByKakaoId(kakaoUser.id())
            .orElseGet(() -> createUser(kakaoUser.id(), kakaoUser.email()));
    if (user.isWithdrawn()) {
      user.disconnectKakaoIdentity();
      userRepository.flush();
      user = createUser(kakaoUser.id(), kakaoUser.email());
    }
    user.updateEmail(kakaoUser.email());
    return issueTokens(user, kakaoUser.nickname());
  }

  @Transactional
  public TokenResponse refresh(String refreshToken) {
    Long userId = parseRefreshTokenUserId(refreshToken);
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));
    LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    if (user.isWithdrawn()
        || user.getRefreshTokenHash() == null
        || user.getRefreshTokenExpiresAt() == null
        || !user.getRefreshTokenExpiresAt().isAfter(now)
        || !MessageDigest.isEqual(
            user.getRefreshTokenHash().getBytes(StandardCharsets.UTF_8),
            hash(refreshToken).getBytes(StandardCharsets.UTF_8))) {
      throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }
    return issueTokens(user, user.getRealName());
  }

  @Transactional
  public void logout(Long userId) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    user.clearRefreshToken();
  }

  private User createUser(Long kakaoId, String email) {
    String safeEmail =
        email == null || email.isBlank() ? "kakao-" + kakaoId + "@users.invalid" : email;
    User user = new User(nextUserId(), kakaoId, safeEmail);
    return userRepository.save(user);
  }

  private long nextUserId() {
    long candidate;
    do {
      candidate = secureRandom.nextLong(MAX_USER_ID_EXCLUSIVE);
    } while (candidate == 0 || userRepository.existsById(candidate));
    return candidate;
  }

  private TokenResponse issueTokens(User user, String suggestedName) {
    Instant issuedAt = clock.instant();
    Instant accessExpiresAt = issuedAt.plusSeconds(properties.jwt().accessTokenSeconds());
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(properties.jwt().issuer())
            .issuedAt(issuedAt)
            .expiresAt(accessExpiresAt)
            .subject(user.getId().toString())
            .claim("role", user.getRole().name())
            .build();
    String accessToken =
        jwtEncoder
            .encode(
                JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    String refreshToken = createRefreshToken(user.getId());
    LocalDateTime refreshExpiresAt =
        LocalDateTime.ofInstant(
            issuedAt.plusSeconds(properties.refreshTokenSeconds()), ZoneOffset.UTC);
    user.updateRefreshToken(hash(refreshToken), refreshExpiresAt);
    return new TokenResponse(
        accessToken,
        refreshToken,
        "Bearer",
        properties.jwt().accessTokenSeconds(),
        user.getRole().name(),
        user.isOnboardingCompleted(),
        normalizeSuggestedName(suggestedName));
  }

  private String normalizeSuggestedName(String suggestedName) {
    if (suggestedName == null || suggestedName.isBlank()) {
      return null;
    }
    return suggestedName.trim();
  }

  private String createRefreshToken(Long userId) {
    byte[] random = new byte[32];
    secureRandom.nextBytes(random);
    return userId + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
  }

  private Long parseRefreshTokenUserId(String refreshToken) {
    try {
      int separator = refreshToken.indexOf('.');
      if (separator < 1) {
        throw new NumberFormatException();
      }
      return Long.valueOf(refreshToken.substring(0, separator));
    } catch (NumberFormatException exception) {
      throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }
  }

  private String hash(String value) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder().encodeToString(digest);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is not available", exception);
    }
  }
}
