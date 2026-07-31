package com.ssafy.MalhaeBom.recording;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class AiCallbackTokenFilter extends OncePerRequestFilter {
  private static final String PATH_PREFIX = "/internal/backend/v1/debate-transcripts/";
  private final ObjectProvider<RecorderProperties> properties;

  public AiCallbackTokenFilter(ObjectProvider<RecorderProperties> properties) {
    this.properties = properties;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    if (!request.getRequestURI().startsWith(PATH_PREFIX)) {
      filterChain.doFilter(request, response);
      return;
    }
    RecorderProperties configured = properties.getIfAvailable();
    String expected = configured == null ? null : configured.aiToBackendToken();
    String actual = request.getHeader("X-AI-Callback-Token");
    if (expected == null || expected.isBlank() || actual == null) {
      response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }
    if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
        actual.getBytes(StandardCharsets.UTF_8))) {
      response.sendError(HttpServletResponse.SC_FORBIDDEN);
      return;
    }
    filterChain.doFilter(request, response);
  }
}
