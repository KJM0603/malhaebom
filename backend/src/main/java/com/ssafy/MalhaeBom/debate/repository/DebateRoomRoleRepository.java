package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DebateRoomRoleRepository extends JpaRepository<DebateRoomRole, Long> {

  @Query(
      "select count(distinct role.debateRoomId) from DebateRoomRole role "
          + "where role.userId = :userId and role.debateRoom.groupId = :groupId "
          + "and role.debateRoom.deletedAt is null")
  long countParticipatedDebates(@Param("userId") Long userId, @Param("groupId") Long groupId);

  // 교사가 토론 중/후 방을 삭제하면 그 방의 토론 이력은 더 이상 노출되지 않아야 하므로
  // debateRoom.deletedAt 이 null 인 것만 조회한다.
  List<DebateRoomRole> findAllByUserIdAndDebateRoomDeletedAtIsNullOrderByDebateRoomCreatedAtDesc(
      Long userId);

  List<DebateRoomRole>
      findAllByUserIdAndDebateRoomGroupIdAndDebateRoomDeletedAtIsNullOrderByDebateRoomCreatedAtDesc(
          Long userId, Long groupId);

  List<DebateRoomRole> findAllByUserIdAndDebateRoomIdAndDebateRoomDeletedAtIsNullOrderByIdAsc(
      Long userId, Long debateRoomId);

  boolean existsByUserIdAndDebateRoomId(Long userId, Long debateRoomId);

  boolean existsByDebateRoomId(Long debateRoomId);

  List<DebateRoomRole> findAllByDebateRoomId(Long debateRoomId);
}
