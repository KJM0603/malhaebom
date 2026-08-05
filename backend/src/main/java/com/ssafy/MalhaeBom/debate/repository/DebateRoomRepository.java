package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DebateRoomRepository
    extends JpaRepository<DebateRoom, Long>, DebateRoomQueryRepository {

  boolean existsByIdAndDeletedAtIsNull(Long id);
}
