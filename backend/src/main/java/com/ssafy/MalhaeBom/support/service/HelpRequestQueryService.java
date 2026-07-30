package com.ssafy.MalhaeBom.support.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.support.dto.HelpRequestLogResponse;
import com.ssafy.MalhaeBom.support.repository.HelpRequestLogRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HelpRequestQueryService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final LearningGroupRepository learningGroupRepository;
  private final HelpRequestLogRepository helpRequestLogRepository;

  public HelpRequestQueryService(
      CurrentUserIdProvider currentUserIdProvider,
      UserRepository userRepository,
      LearningGroupRepository learningGroupRepository,
      HelpRequestLogRepository helpRequestLogRepository) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.userRepository = userRepository;
    this.learningGroupRepository = learningGroupRepository;
    this.helpRequestLogRepository = helpRequestLogRepository;
  }

  @Transactional(readOnly = true)
  public PageResponse<HelpRequestLogResponse> getGroupHelpRequests(
      Long groupId, int page, int size) {
    User teacher = getCurrentUser();
    if (teacher.getRole() != UserRole.ROLE_TEACHER) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    LearningGroup group =
        learningGroupRepository
            .findById(groupId)
            .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));
    if (!teacher.getId().equals(group.getOwnerUserId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    if (page < 0 || size < 1 || size > 100) {
      throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }

    PageRequest pageable =
        PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
    return PageResponse.from(
        helpRequestLogRepository
            .findAllByDebateRoomGroupId(groupId, pageable)
            .map(HelpRequestLogResponse::from));
  }

  private User getCurrentUser() {
    User user =
        userRepository
            .findById(currentUserIdProvider.currentUserId())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    return user;
  }
}
