package com.ssafy.MalhaeBom.evaluation;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.List;

public final class EvaluationAiContract {

  private EvaluationAiContract() {}

  public record EvaluationRequest(
      @JsonProperty("debate_room_id") Long debateRoomId,
      String topic,
      String format,
      List<TeamRequest> teams) {}

  public record TeamRequest(
      String side,
      @JsonProperty("team_name") String teamName,
      List<UserRequest> users) {}

  public record UserRequest(
      @JsonProperty("user_id") Long userId,
      List<TranscriptRequest> transcripts) {}

  public record TranscriptRequest(
      @JsonProperty("transcript_id") Long transcriptId,
      String role,
      @JsonProperty("stage_order") int stageOrder,
      String content,
      @JsonProperty("spoken_at") LocalDateTime spokenAt,
      @JsonProperty("ended_at") LocalDateTime endedAt) {}

  public record ExecutionResponse(
      Long debateRoomId,
      int teamReportCount,
      int individualReportCount,
      List<Long> growthGeneratedUserIds) {}
}
