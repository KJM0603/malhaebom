package com.ssafy.MalhaeBom.auth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.ssafy.MalhaeBom.recording.AiCallbackTokenFilter;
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

  @Test
  void callbackFilterIsOwnedOnlyByTheSecurityFilterChain() {
    SecurityConfig config = new SecurityConfig();
    AiCallbackTokenFilter filter = mock(AiCallbackTokenFilter.class);

    var registration = config.aiCallbackFilterRegistration(filter);

    assertThat(registration.isEnabled()).isFalse();
    assertThat(registration.getFilter()).isSameAs(filter);
  }
}
