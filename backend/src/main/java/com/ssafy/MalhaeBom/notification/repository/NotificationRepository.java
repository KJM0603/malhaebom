package com.ssafy.MalhaeBom.notification.repository;

import com.ssafy.MalhaeBom.notification.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {}
