package com.ssafy.MalhaeBom.onboarding.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class OnboardingWebConfig implements WebMvcConfigurer {

  private final OnboardingInterceptor onboardingInterceptor;

  public OnboardingWebConfig(OnboardingInterceptor onboardingInterceptor) {
    this.onboardingInterceptor = onboardingInterceptor;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(onboardingInterceptor)
        .addPathPatterns("/api/**")
        .excludePathPatterns(
            "/api/onboarding",
            "/api/onboarding/**",
            "/api/auth/**",
            "/api/dev/livekit/**");
  }
}
