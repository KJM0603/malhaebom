package com.ssafy.MalhaeBom.onboarding.dto;

import com.ssafy.MalhaeBom.user.domain.UserRole;

public enum OnboardingRole {
    STUDENT(UserRole.ROLE_STUDENT),
    TEACHER(UserRole.ROLE_TEACHER);

    private final UserRole userRole;

    OnboardingRole(UserRole userRole) {
        this.userRole = userRole;
    }

    public UserRole toUserRole() {
        return userRole;
    }
}
