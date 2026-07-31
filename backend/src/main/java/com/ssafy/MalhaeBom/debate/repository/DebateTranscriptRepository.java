package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DebateTranscriptRepository extends JpaRepository<DebateTranscript, Long> {

  List<DebateTranscript> findAllByDebateRoomRoleIdOrderBySpokenAtAsc(Long debateRoomRoleId);

  @Query(
      "select transcript from DebateTranscript transcript "
          + "join transcript.debateRoomRole roomRole "
          + "join roomRole.debateRoleDefinition definition "
          + "where roomRole.debateRoomId = :debateRoomId "
          + "and definition.stageOrder = :stageOrder")
  List<DebateTranscript> findAllByDebateRoomIdAndStageOrder(
      @Param("debateRoomId") Long debateRoomId, @Param("stageOrder") int stageOrder);
}
