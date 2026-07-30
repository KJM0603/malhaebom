package com.ssafy.MalhaeBom.support.repository;

import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HelpRequestLogRepository extends JpaRepository<HelpRequestLog, Long> {

  Page<HelpRequestLog> findAllByDebateRoomGroupId(Long groupId, Pageable pageable);
}
