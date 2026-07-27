package com.ssafy.MalhaeBom.onboarding.config;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.onboarding.service.OnboardingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class OnboardingInterceptor implements HandlerInterceptor {

    private final CurrentUserIdProvider currentUserIdProvider;
    private final OnboardingService onboardingService;

    public OnboardingInterceptor(
            CurrentUserIdProvider currentUserIdProvider, OnboardingService onboardingService) {
        this.currentUserIdProvider = currentUserIdProvider;
        this.onboardingService = onboardingService;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!onboardingService.isCompleted(currentUserIdProvider.currentUserId())) {
            throw new BusinessException(ErrorCode.ONBOARDING_REQUIRED);
        }
        return true;
    }
}
