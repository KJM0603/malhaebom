package com.ssafy.MalhaeBom.notification.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.notification.dto.NotificationResponse;
import com.ssafy.MalhaeBom.notification.dto.UnreadNotificationCountResponse;
import com.ssafy.MalhaeBom.notification.repository.NotificationRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final NotificationRepository notificationRepository;

  public NotificationService(
      CurrentUserIdProvider currentUserIdProvider,
      UserRepository userRepository,
      NotificationRepository notificationRepository) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.userRepository = userRepository;
    this.notificationRepository = notificationRepository;
  }

  @Transactional(readOnly = true)
  public PageResponse<NotificationResponse> getNotifications(int page, int size) {
    Long teacherId = currentTeacherId();
    validatePage(page, size);
    PageRequest pageable =
        PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
    return PageResponse.from(
        notificationRepository
            .findAllByRecipientUserId(teacherId, pageable)
            .map(NotificationResponse::from));
  }

  @Transactional(readOnly = true)
  public UnreadNotificationCountResponse getUnreadCount() {
    Long teacherId = currentTeacherId();
    return new UnreadNotificationCountResponse(
        notificationRepository.countByRecipientUserIdAndReadFalse(teacherId));
  }

  @Transactional
  public void markAllRead() {
    Long teacherId = currentTeacherId();
    notificationRepository.markAllReadByRecipientUserId(teacherId);
  }

  @Transactional
  public NotificationResponse markRead(Long notificationId) {
    Long teacherId = currentTeacherId();
    Notification notification =
        notificationRepository
            .findByIdAndRecipientUserId(notificationId, teacherId)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    notification.markRead();
    return NotificationResponse.from(notification);
  }

  @Transactional(readOnly = true)
  public Long currentTeacherId() {
    User user =
        userRepository
            .findById(currentUserIdProvider.currentUserId())
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    if (user.getRole() != UserRole.ROLE_TEACHER) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return user.getId();
  }

  private void validatePage(int page, int size) {
    if (page < 0 || size < 1 || size > 100) {
      throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }
  }
}
