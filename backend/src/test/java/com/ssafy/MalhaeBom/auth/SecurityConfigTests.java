package com.ssafy.MalhaeBom.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SecurityConfigTests {

  @Test
  void rejectsMissingJwtSecretWhenJwtAuthenticationIsEnabled() {
    SecurityConfig config = new SecurityConfig();
    AuthProperties properties =
        new AuthProperties(
            new AuthProperties.Jwt("", "malhaebom-backend", 1800),
            1_209_600,
            new AuthProperties.Kakao("", "", "", "", ""));

    assertThatThrownBy(() -> config.jwtDecoder(properties))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JWT_SECRET");
  }
}
