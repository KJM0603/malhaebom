package com.ssafy.MalhaeBom.auth;

import static org.springframework.security.config.Customizer.withDefaults;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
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
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import com.ssafy.MalhaeBom.recording.AiCallbackTokenFilter;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

  /** The callback filter is owned by Spring Security, not the servlet container. */
  @Bean
  FilterRegistrationBean<AiCallbackTokenFilter> aiCallbackFilterRegistration(
      AiCallbackTokenFilter callbackFilter) {
    FilterRegistrationBean<AiCallbackTokenFilter> registration =
        new FilterRegistrationBean<>(callbackFilter);
    registration.setEnabled(false);
    return registration;
  }

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "true")
  SecurityFilterChain dummySecurityFilterChain(HttpSecurity http, AiCallbackTokenFilter callbackFilter) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .addFilterBefore(callbackFilter, UsernamePasswordAuthenticationFilter.class)
        .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
        .build();
  }

  @Bean
  @ConditionalOnProperty(name = "app.dummy-auth.enabled", havingValue = "false")
  SecurityFilterChain jwtSecurityFilterChain(HttpSecurity http, AiCallbackTokenFilter callbackFilter) throws Exception {
    return http.csrf(csrf -> csrf.disable())
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize -> {
              authorize
                  .requestMatchers(
                      "/",
                      "/health",
                      "/actuator/**",
                      "/api-docs/**",
                      "/swagger-ui/**",
                      "/swagger-ui.html",
                      "/ws/**",
                      "/internal/backend/v1/**")
                  .permitAll()
                  .requestMatchers(HttpMethod.POST, "/api/auth/kakao/login", "/api/auth/refresh")
                  .permitAll();
              authorize.anyRequest().authenticated();
            })
        .addFilterBefore(callbackFilter, UsernamePasswordAuthenticationFilter.class)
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
        new ImmutableSecret<>(jwtSecretBytes(properties)));
  }

  private SecretKey secretKey(AuthProperties properties) {
    return new SecretKeySpec(jwtSecretBytes(properties), "HmacSHA256");
  }

  private byte[] jwtSecretBytes(AuthProperties properties) {
    String secret = properties.jwt().secret();
    if (secret == null || secret.isBlank()) {
      throw new IllegalStateException("JWT_SECRET must be configured when dummy auth is disabled.");
    }
    byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
    if (secretBytes.length < 32) {
      throw new IllegalStateException("JWT_SECRET must be at least 32 bytes.");
    }
    return secretBytes;
  }
}
