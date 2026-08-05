package com.ssafy.MalhaeBom.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(Jwt jwt, long refreshTokenSeconds, Kakao kakao) {
  public record Jwt(String secret, String issuer, long accessTokenSeconds) {}

  public record Kakao(
      String clientId,
      String clientSecret,
      String redirectUri,
      String tokenUri,
      String userInfoUri) {}
}
