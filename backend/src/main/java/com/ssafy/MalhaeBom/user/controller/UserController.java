package com.ssafy.MalhaeBom.user.controller;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateRequest;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateResponse;
import com.ssafy.MalhaeBom.user.dto.WithdrawalResponse;
import com.ssafy.MalhaeBom.user.service.UserService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/me")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "dummyUser")
public class UserController {

  private final UserService userService;
  private final CurrentUserIdProvider currentUserIdProvider;

  public UserController(UserService userService, CurrentUserIdProvider currentUserIdProvider) {
    this.userService = userService;
    this.currentUserIdProvider = currentUserIdProvider;
  }

  @PatchMapping("/profile")
  public ProfileImageUpdateResponse updateProfileImage(
      @Valid @RequestBody ProfileImageUpdateRequest request) {
    return userService.updateProfileImage(currentUserIdProvider.currentUserId(), request);
  }

  @DeleteMapping
  public WithdrawalResponse withdraw() {
    return userService.withdraw(currentUserIdProvider.currentUserId());
  }
}
