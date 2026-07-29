package com.ssafy.MalhaeBom.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
public class KakaoOAuthClient {

  private final RestClient restClient;
  private final AuthProperties.Kakao properties;

  public KakaoOAuthClient(AuthProperties authProperties) {
    this.restClient = RestClient.builder().build();
    this.properties = authProperties.kakao();
  }

  public KakaoUser fetchUser(String authorizationCode) {
    validateConfiguration();
    try {
      KakaoToken token = exchangeToken(authorizationCode);
      return Objects.requireNonNull(
          restClient
              .get()
              .uri(properties.userInfoUri())
              .headers(headers -> headers.setBearerAuth(token.accessToken()))
              .retrieve()
              .body(KakaoUser.class));
    } catch (RestClientException | NullPointerException exception) {
      throw new BusinessException(ErrorCode.INVALID_AUTHORIZATION_CODE);
    }
  }

  private KakaoToken exchangeToken(String authorizationCode) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "authorization_code");
    form.add("client_id", properties.clientId());
    form.add("redirect_uri", properties.redirectUri());
    form.add("code", authorizationCode);
    if (properties.clientSecret() != null && !properties.clientSecret().isBlank()) {
      form.add("client_secret", properties.clientSecret());
    }
    return restClient
        .post()
        .uri(properties.tokenUri())
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(form)
        .retrieve()
        .body(KakaoToken.class);
  }

  private void validateConfiguration() {
    if (properties.clientId() == null || properties.clientId().isBlank()) {
      throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
    }
  }

  record KakaoToken(@JsonProperty("access_token") String accessToken) {}

  public record KakaoUser(Long id, @JsonProperty("kakao_account") KakaoAccount account) {
    public String email() {
      return account == null ? null : account.email();
    }

    public String nickname() {
      return account == null || account.profile() == null ? null : account.profile().nickname();
    }
  }

  public record KakaoAccount(String email, KakaoProfile profile) {}

  public record KakaoProfile(String nickname) {}
}
