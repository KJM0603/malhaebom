package com.ssafy.MalhaeBom.auth;

import static org.springframework.security.config.Customizer.withDefaults;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "true", matchIfMissing = true)
  SecurityFilterChain dummySecurityFilterChain(HttpSecurity http) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
        .build();
  }

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
  SecurityFilterChain jwtSecurityFilterChain(
      HttpSecurity http,
      @Value("${app.websocket.public-handshake-enabled:false}")
          boolean publicWebSocketHandshakeEnabled)
      throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize -> {
              authorize
                  .requestMatchers(
                      "/", "/health", "/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                  .permitAll()
                  .requestMatchers(HttpMethod.POST, "/api/auth/kakao/login", "/api/auth/refresh")
                  .permitAll();
              if (publicWebSocketHandshakeEnabled) {
                authorize.requestMatchers("/ws/**").permitAll();
              }
              authorize.anyRequest().authenticated();
            })
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(withDefaults()))
        .build();
  }

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
  JwtDecoder jwtDecoder(AuthProperties properties) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(properties)).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
    return decoder;
  }

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
  JwtEncoder jwtEncoder(AuthProperties properties) {
    return new NimbusJwtEncoder(
        new ImmutableSecret<>(properties.jwt().secret().getBytes(StandardCharsets.UTF_8)));
  }

  private SecretKey secretKey(AuthProperties properties) {
    return new SecretKeySpec(
        properties.jwt().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  }
}
