package com.ssafy.MalhaeBom.debate.repository;

import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DebateTranscriptRepository extends JpaRepository<DebateTranscript, Long> {

  List<DebateTranscript> findAllByDebateRoomRoleIdOrderBySpokenAtAsc(Long debateRoomRoleId);
}
