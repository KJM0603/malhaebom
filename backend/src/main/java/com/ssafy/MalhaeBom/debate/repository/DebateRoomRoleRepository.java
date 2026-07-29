package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DebateRoomRoleRepository extends JpaRepository<DebateRoomRole, Long> {

  @Query(
      "select count(distinct role.debateRoomId) from DebateRoomRole role "
          + "where role.userId = :userId and role.debateRoom.groupId = :groupId")
  long countParticipatedDebates(@Param("userId") Long userId, @Param("groupId") Long groupId);
}
