package com.ssafy.MalhaeBom.notification.repository;

import com.ssafy.MalhaeBom.notification.domain.Notification;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

  Page<Notification> findAllByRecipientUserId(Long recipientUserId, Pageable pageable);

  long countByRecipientUserIdAndReadFalse(Long recipientUserId);

  Optional<Notification> findByIdAndRecipientUserId(Long id, Long recipientUserId);

  @Modifying
  @Query(
      "update Notification n set n.read = true "
          + "where n.recipientUserId = :recipientUserId and n.read = false")
  int markAllReadByRecipientUserId(@Param("recipientUserId") Long recipientUserId);

  Optional<Notification> findFirstByRecipientUserIdAndTypeAndReferenceIdOrderByIdDesc(
      Long recipientUserId, String type, Long referenceId);
}
