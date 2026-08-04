package com.ssafy.MalhaeBom.evaluation;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.EvaluationRequest;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.TeamRequest;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.TranscriptRequest;
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.UserRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class EvaluationRequestFactory {

  private final DebateRoomRepository roomRepository;
  private final DebateRoomRoleRepository roleRepository;
  private final DebateTranscriptRepository transcriptRepository;

  public EvaluationRequestFactory(
      DebateRoomRepository roomRepository,
      DebateRoomRoleRepository roleRepository,
      DebateTranscriptRepository transcriptRepository) {
    this.roomRepository = roomRepository;
    this.roleRepository = roleRepository;
    this.transcriptRepository = transcriptRepository;
  }

  @Transactional(readOnly = true)
  public EvaluationRequest create(Long debateRoomId) {
    DebateRoom room = roomRepository.findById(debateRoomId)
        .orElseThrow(() -> new BusinessException(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    List<DebateRoomRole> roles = roleRepository.findAllByDebateRoomId(debateRoomId).stream()
        .filter(role -> role.getUserId() != null)
        .sorted(Comparator.comparingInt(
            role -> role.getDebateRoleDefinition().getStageOrder()))
        .toList();
    if (roles.isEmpty()) {
      throw new BusinessException(ErrorCode.EVALUATION_INPUT_NOT_READY);
    }

    Map<String, Map<Long, List<TranscriptRequest>>> transcriptsBySideAndUser =
        new LinkedHashMap<>();
    for (DebateRoomRole role : roles) {
      String side = normalizeSide(role.getDebateRoleDefinition().getTeamSide());
      // 녹음 실패(FAILED)나 내용이 빈 전사는 평가 대상에서 제외한다. 발언 하나가 빠졌다고
      // 토론 전체를 평가 불가로 만들지 않는다.
      List<DebateTranscript> transcripts =
          transcriptRepository.findAllByDebateRoomRoleIdOrderBySpokenAtAsc(role.getId()).stream()
              .filter(transcript -> transcript.getStatus() == DebateTranscriptStatus.COMPLETED
                  && transcript.getTranscriptContent() != null
                  && !transcript.getTranscriptContent().isBlank())
              .toList();
      if (transcripts.isEmpty()) {
        continue;
      }
      List<TranscriptRequest> target = transcriptsBySideAndUser
          .computeIfAbsent(side, ignored -> new LinkedHashMap<>())
          .computeIfAbsent(role.getUserId(), ignored -> new ArrayList<>());
      for (DebateTranscript transcript : transcripts) {
        target.add(new TranscriptRequest(
            transcript.getId(),
            role.getDebateRoleDefinition().getRoleName(),
            role.getDebateRoleDefinition().getStageOrder(),
            transcript.getTranscriptContent(),
            transcript.getSpokenAt(),
            transcript.getEndedAt()));
      }
    }
    if (!transcriptsBySideAndUser.keySet().equals(java.util.Set.of("AFF", "NEG"))) {
      throw new BusinessException(ErrorCode.EVALUATION_INPUT_NOT_READY);
    }

    List<TeamRequest> teams = List.of(
        team("AFF", "찬성 팀", transcriptsBySideAndUser.get("AFF")),
        team("NEG", "반대 팀", transcriptsBySideAndUser.get("NEG")));
    return new EvaluationRequest(
        room.getId(), room.getDebateTopic(), room.getDebateType(), teams);
  }

  private TeamRequest team(
      String side,
      String teamName,
      Map<Long, List<TranscriptRequest>> transcriptsByUser) {
    List<UserRequest> users = transcriptsByUser.entrySet().stream()
        .map(entry -> new UserRequest(
            entry.getKey(),
            entry.getValue().stream()
                .sorted(Comparator.comparingInt(TranscriptRequest::stageOrder)
                    .thenComparing(TranscriptRequest::spokenAt)
                    .thenComparing(TranscriptRequest::transcriptId))
                .toList()))
        .toList();
    return new TeamRequest(side, teamName, users);
  }

  private String normalizeSide(String rawSide) {
    String side = rawSide == null ? "" : rawSide.trim().toUpperCase(Locale.ROOT);
    return switch (side) {
      case "AFF", "PRO", "찬성" -> "AFF";
      case "NEG", "CON", "반대" -> "NEG";
      default -> throw new BusinessException(ErrorCode.EVALUATION_INPUT_NOT_READY);
    };
  }
}
