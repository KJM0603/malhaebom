package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;

public interface DebateTranscriptRepository extends JpaRepository<DebateTranscript, Long> {

  List<DebateTranscript> findAllByDebateRoomRoleIdOrderBySpokenAtAsc(Long debateRoomRoleId);

  List<DebateTranscript> findAllByDebateRoomRoleIdIn(java.util.Collection<Long> debateRoomRoleIds);

  @Query("select transcript from DebateTranscript transcript "
      + "join fetch transcript.debateRoomRole roomRole "
      + "where roomRole.debateRoomId = :debateRoomId")
  List<DebateTranscript> findAllByDebateRoomId(
      @Param("debateRoomId") Long debateRoomId);

  @Query(
      "select transcript from DebateTranscript transcript "
          + "join transcript.debateRoomRole roomRole "
          + "join roomRole.debateRoleDefinition definition "
          + "where roomRole.debateRoomId = :debateRoomId "
          + "and definition.stageOrder = :stageOrder")
  List<DebateTranscript> findAllByDebateRoomIdAndStageOrder(
      @Param("debateRoomId") Long debateRoomId, @Param("stageOrder") int stageOrder);

  @Query(
      "select transcript from DebateTranscript transcript "
          + "join transcript.debateRoomRole roomRole "
          + "join roomRole.debateRoleDefinition definition "
          + "where roomRole.debateRoomId = :debateRoomId "
          + "and definition.stageOrder = :stageOrder "
          + "and roomRole.userId in :userIds")
  List<DebateTranscript> findAllByDebateRoomIdAndStageOrderAndUserIdIn(
      @Param("debateRoomId") Long debateRoomId,
      @Param("stageOrder") int stageOrder,
      @Param("userIds") java.util.Collection<Long> userIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from DebateTranscript t where t.recordingId = :recordingId")
  java.util.Optional<DebateTranscript> findByRecordingIdForUpdate(
      @Param("recordingId") String recordingId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from DebateTranscript t where t.id = :transcriptId")
  java.util.Optional<DebateTranscript> findByIdForUpdate(@Param("transcriptId") Long transcriptId);

  List<DebateTranscript> findAllByStatusInAndRecordingDeadlineBefore(
      java.util.Collection<DebateTranscriptStatus> statuses, LocalDateTime deadline);

  @Query("select t.id as transcriptId, role.userId as userId, definition.stageOrder as stageOrder, "
      + "t.recordingId as recordingId, t.status as status, "
      + "definition.teamSide as team, definition.roleName as role "
      + "from DebateTranscript t join DebateRoomRole role on role.id = t.debateRoomRoleId "
      + "join DebateRoleDefinition definition on definition.id = role.debateRoleDefinitionId "
      + "where role.debateRoomId = :debateRoomId order by definition.stageOrder, t.id")
  List<RecorderTranscriptProjection> findRecorderProjectionByDebateRoomId(
      @Param("debateRoomId") Long debateRoomId);

  List<DebateTranscript> findAllByRecordingIdStartingWith(String recordingIdPrefix);

  @Query("select count(t) from DebateTranscript t join DebateRoomRole role "
      + "on role.id = t.debateRoomRoleId where role.debateRoomId = :debateRoomId")
  long countByDebateRoomId(@Param("debateRoomId") Long debateRoomId);

  @Query("select count(t) from DebateTranscript t join DebateRoomRole role "
      + "on role.id = t.debateRoomRoleId where role.debateRoomId = :debateRoomId "
      + "and t.status = :status")
  long countByDebateRoomIdAndStatus(
      @Param("debateRoomId") Long debateRoomId,
      @Param("status") DebateTranscriptStatus status);

  @Query("select role.debateRoomId from DebateTranscript t join DebateRoomRole role "
      + "on role.id = t.debateRoomRoleId where t.id = :transcriptId")
  java.util.Optional<Long> findDebateRoomIdByTranscriptId(
      @Param("transcriptId") Long transcriptId);

  @Query("select (count(t) > 0) from DebateTranscript t join DebateRoomRole role "
      + "on role.id = t.debateRoomRoleId where t.id = :transcriptId "
      + "and role.userId = :userId and role.debateRoomId = :debateRoomId")
  boolean existsEvaluationTarget(
      @Param("transcriptId") Long transcriptId,
      @Param("userId") Long userId,
      @Param("debateRoomId") Long debateRoomId);

  interface RecorderTranscriptProjection {
    Long getTranscriptId();
    Long getUserId();
    Integer getStageOrder();
    String getRecordingId();
    DebateTranscriptStatus getStatus();
    String getTeam();
    String getRole();
  }
}
