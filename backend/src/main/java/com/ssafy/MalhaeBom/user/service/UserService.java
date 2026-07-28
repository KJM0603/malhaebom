package com.ssafy.MalhaeBom.user.service;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateRequest;
import com.ssafy.MalhaeBom.user.dto.ProfileImageUpdateResponse;
import com.ssafy.MalhaeBom.user.dto.WithdrawalResponse;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private final UserRepository userRepository;
  private final Clock clock;

  @Autowired
  public UserService(UserRepository userRepository) {
    this(userRepository, Clock.systemDefaultZone());
  }

  UserService(UserRepository userRepository, Clock clock) {
    this.userRepository = userRepository;
    this.clock = clock;
  }

  @Transactional
  public ProfileImageUpdateResponse updateProfileImage(
      Long userId, ProfileImageUpdateRequest request) {
    User user = findActiveUser(userId);
    user.updateProfileImage(request.profileImageId());
    return new ProfileImageUpdateResponse(user.getId(), user.getProfileImageId());
  }

  @Transactional
  public WithdrawalResponse withdraw(Long userId) {
    User user = findActiveUser(userId);
    LocalDateTime withdrawnAt = LocalDateTime.now(clock);
    user.withdraw(withdrawnAt);
    return new WithdrawalResponse(user.getId(), withdrawnAt);
  }

  private User findActiveUser(Long userId) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    return user;
  }
}
