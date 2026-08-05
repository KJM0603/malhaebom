package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.MalhaeBom.config.TestRedisRepositoryConfig;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateRoleDefinitionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.EvaluationRequestMessage;
import com.ssafy.MalhaeBom.evaluation.EvaluationMessages.EvaluationResultMessage;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRedisRepositoryConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RecordingEvaluationIntegrationTests {
  private static final String CALLBACK_TOKEN = "recording-evaluation-token";

  @Autowired MockMvc mockMvc;
  @Autowired UserRepository userRepository;
  @Autowired LearningGroupRepository groupRepository;
  @Autowired DebateRoomRepository roomRepository;
  @Autowired DebateRoleDefinitionRepository definitionRepository;
  @Autowired DebateRoomRoleRepository roleRepository;
  @Autowired DebateTranscriptRepository transcriptRepository;
  @Autowired TeamReportRepository teamReportRepository;
  @Autowired IndividualReportRepository individualReportRepository;
  @Autowired TranscriptAiReportRepository transcriptReportRepository;
  @Autowired FinalReportRepository finalReportRepository;
  @Autowired EvaluationResultListener resultListener;
  @Autowired @Qualifier("evaluationObjectMapper") ObjectMapper evaluationObjectMapper;
  @MockitoBean RabbitTemplate rabbitTemplate;

  @DynamicPropertySource
  static void evaluationProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url",
        () -> "jdbc:h2:mem:recording-evaluation;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
    registry.add("spring.datasource.username", () -> "sa");
    registry.add("spring.datasource.password", () -> "");
    registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    registry.add("recorder.ai-to-backend-token", () -> CALLBACK_TOKEN);
  }

  @Test
  void completedCallbacksPublishOneEvaluationOnlyAfterTheLastTranscript() throws Exception {
    User affUser = userRepository.save(new User(301L, 9301L, "auto-aff@example.test"));
    User negUser = userRepository.save(new User(302L, 9302L, "auto-neg@example.test"));
    LearningGroup group = groupRepository.save(
        new LearningGroup("AUTO1", "자동 평가 검증반", "합성 데이터", affUser.getId()));
    DebateRoom room = roomRepository.save(
        DebateRoom.create("자동 평가 연결", "교내 스마트폰 사용", "CEDA",
            affUser.getId(), group.getGroupId()));
    DebateTranscript affTranscript = savePendingTranscript(
        room, affUser, "AFF", "찬성 입론", 1, "recording-aff");
    DebateTranscript negTranscript = savePendingTranscript(
        room, negUser, "NEG", "반대 입론", 2, "recording-neg");

    sendCompletedCallback(
        affTranscript.getId(), "recording-aff", "job-aff",
        "긴급 연락을 위해 스마트폰이 필요합니다.");

    Thread.sleep(300);
    verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    assertThat(finalReportRepository.existsById(room.getId())).isFalse();

    sendCompletedCallback(
        negTranscript.getId(), "recording-neg", "job-neg",
        "수업 집중을 위해 사용을 제한해야 합니다.");

    // 마지막 전사가 종결된 뒤에만 평가 요청 한 건이 큐로 발행된다.
    ArgumentCaptor<Object> messageCaptor = ArgumentCaptor.forClass(Object.class);
    verify(rabbitTemplate, timeout(10_000)).convertAndSend(
        eq(EvaluationMessages.EXCHANGE),
        eq(EvaluationMessages.EVALUATION_REQUEST_ROUTING_KEY),
        messageCaptor.capture());
    EvaluationRequestMessage published =
        (EvaluationRequestMessage) messageCaptor.getValue();
    String publishedJson = evaluationObjectMapper.writeValueAsString(published);
    assertThat(publishedJson).contains("\"debate_room_id\":" + room.getId());
    assertThat(publishedJson).contains("긴급 연락을 위해 스마트폰이 필요합니다.");
    assertThat(publishedJson).contains("수업 집중을 위해 사용을 제한해야 합니다.");

    // AI 결과가 도착하면 리포트가 저장된다.
    resultListener.onEvaluationResult(new EvaluationResultMessage(
        room.getId(),
        Instant.now(),
        "COMPLETED",
        null,
        evaluationObjectMapper.readTree(completedResult(
            room.getId(), affUser.getId(), negUser.getId(),
            affTranscript.getId(), negTranscript.getId()))));

    assertThat(teamReportRepository.count()).isEqualTo(2);
    assertThat(individualReportRepository.count()).isEqualTo(2);
    assertThat(transcriptReportRepository.count()).isEqualTo(2);
    assertThat(finalReportRepository.existsById(room.getId())).isTrue();

    // 결과 메시지가 재전달되어도 이미 저장된 방은 멱등하게 무시한다.
    resultListener.onEvaluationResult(new EvaluationResultMessage(
        room.getId(),
        Instant.now(),
        "COMPLETED",
        null,
        evaluationObjectMapper.readTree(completedResult(
            room.getId(), affUser.getId(), negUser.getId(),
            affTranscript.getId(), negTranscript.getId()))));
    assertThat(teamReportRepository.count()).isEqualTo(2);

    // 같은 전사의 중복 callback도 추가 발행을 만들지 않는다.
    sendCompletedCallback(
        negTranscript.getId(), "recording-neg", "job-neg",
        "수업 집중을 위해 사용을 제한해야 합니다.");
    Thread.sleep(300);
    verify(rabbitTemplate).convertAndSend(
        eq(EvaluationMessages.EXCHANGE),
        eq(EvaluationMessages.EVALUATION_REQUEST_ROUTING_KEY),
        any(Object.class));
  }

  private DebateTranscript savePendingTranscript(
      DebateRoom room,
      User user,
      String side,
      String roleName,
      int stageOrder,
      String recordingId) {
    DebateRoleDefinition definition = definitionRepository.save(
        DebateRoleDefinition.create("CEDA", side, roleName, stageOrder, 60));
    DebateRoomRole role = roleRepository.save(
        DebateRoomRole.create(room.getId(), user.getId(), definition.getId()));
    DebateTranscript transcript = DebateTranscript.create(
        role.getId(), LocalDateTime.now().minusMinutes(2), LocalDateTime.now().minusMinutes(1));
    transcript.assignRecording(recordingId, LocalDateTime.now().plusMinutes(5));
    return transcriptRepository.saveAndFlush(transcript);
  }

  private void sendCompletedCallback(
      Long transcriptId,
      String recordingId,
      String jobId,
      String text) throws Exception {
    String body = """
        {
          "recordingId":"%s",
          "attempt":1,
          "jobId":"%s",
          "status":"COMPLETED",
          "text":"%s",
          "language":"ko",
          "model":"whisper-1"
        }
        """.formatted(recordingId, jobId, text);
    mockMvc.perform(put("/internal/backend/v1/debate-transcripts/{transcriptId}/transcription",
            transcriptId)
            .header("X-AI-Callback-Token", CALLBACK_TOKEN)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk());
  }

  private static String completedResult(
      Long roomId, Long affUserId, Long negUserId, Long affTranscriptId, Long negTranscriptId) {
    return """
        {
          "debate_room_id":%d,
          "team_reports":[
            {"team_name":"찬성팀","side":"AFF","strategy_summary":"긴급 연락 필요성을 중심으로 논지를 전개했다.","priority_improvement":"근거를 구체화한다.","criteria":[{"criterion_code":"T1","rating":"strong","observation":"입장이 분명하다.","improvement":"수치를 추가한다."}]},
            {"team_name":"반대팀","side":"NEG","strategy_summary":"수업 집중을 중심으로 논지를 전개했다.","priority_improvement":"대안을 구체화한다.","criteria":[{"criterion_code":"T1","rating":"partial","observation":"입장이 드러난다.","improvement":"논지를 연결한다."}]}
          ],
          "individual_reports":[
            {"user_id":%d,"priority_improvement":"근거를 구체화한다.","growth_observation":{"metrics":[]},"criteria":[{"criterion_code":"P1","rating":"strong","observation":"주장이 분명하다.","improvement":"수치를 추가한다."}],"utterance_feedbacks":[{"transcript_id":%d,"feedbacks":[{"criterion_code":"P1","quoted_text":"긴급 연락을 위해","observation":"핵심 주장을 제시했다.","improvement":"사례를 추가한다.","suggested_phrase":"긴급 상황 사례를 함께 제시하겠습니다."}]}]},
            {"user_id":%d,"priority_improvement":"대안을 구체화한다.","growth_observation":{"metrics":[]},"criteria":[{"criterion_code":"P1","rating":"partial","observation":"입장이 드러난다.","improvement":"대안을 추가한다."}],"utterance_feedbacks":[{"transcript_id":%d,"feedbacks":[{"criterion_code":"P1","quoted_text":"사용을 제한해야","observation":"반대 입장을 제시했다.","improvement":"허용 범위를 제안한다.","suggested_phrase":"수업 외 시간에는 허용할 수 있습니다."}]}]}
          ],
          "transcript_feedbacks":[]
        }
        """.formatted(roomId, affUserId, affTranscriptId, negUserId, negTranscriptId);
  }
}
