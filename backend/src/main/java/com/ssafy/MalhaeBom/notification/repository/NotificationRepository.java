package com.ssafy.MalhaeBom.notification.repository;

import com.ssafy.MalhaeBom.notification.domain.Notification;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

  Page<Notification> findAllByRecipientUserId(Long recipientUserId, Pageable pageable);

  long countByRecipientUserIdAndReadFalse(Long recipientUserId);

  Optional<Notification> findByIdAndRecipientUserId(Long id, Long recipientUserId);

  Optional<Notification> findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
      Long recipientUserId, String type, Long referenceId);
}
