package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.ssafy.MalhaeBom.config.TestRedisRepositoryConfig;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateRoleDefinitionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestRedisRepositoryConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RecordingEvaluationIntegrationTests {
  private static final String CALLBACK_TOKEN = "recording-evaluation-token";
  private static final HttpServer AI_SERVER = startAiServer();
  private static final AtomicInteger EVALUATION_REQUEST_COUNT = new AtomicInteger();
  private static volatile String evaluationRequest;
  private static volatile String jobResponse;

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

  @DynamicPropertySource
  static void evaluationProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url",
        () -> "jdbc:h2:mem:recording-evaluation;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
    registry.add("spring.datasource.username", () -> "sa");
    registry.add("spring.datasource.password", () -> "");
    registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    registry.add("recorder.ai-base-url",
        () -> "http://127.0.0.1:" + AI_SERVER.getAddress().getPort());
    registry.add("recorder.backend-callback-token", () -> CALLBACK_TOKEN);
    registry.add("recorder.ai-to-backend-token", () -> CALLBACK_TOKEN);
    registry.add("recorder.result-timeout-seconds", () -> "10");
  }

  @BeforeEach
  void resetAiServerState() {
    EVALUATION_REQUEST_COUNT.set(0);
    evaluationRequest = null;
    jobResponse = null;
  }

  @AfterAll
  static void stopServer() {
    AI_SERVER.stop(0);
  }

  @Test
  void completedCallbacksTriggerOneEvaluationOnlyAfterTheLastTranscript() throws Exception {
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
    jobResponse = completedJob(room.getId(), affUser.getId(), negUser.getId(),
        affTranscript.getId(), negTranscript.getId());

    sendCompletedCallback(
        affTranscript.getId(), "recording-aff", "job-aff",
        "긴급 연락을 위해 스마트폰이 필요합니다.");

    Thread.sleep(300);
    assertThat(EVALUATION_REQUEST_COUNT).hasValue(0);
    assertThat(finalReportRepository.existsById(room.getId())).isFalse();

    sendCompletedCallback(
        negTranscript.getId(), "recording-neg", "job-neg",
        "수업 집중을 위해 사용을 제한해야 합니다.");

    await(Duration.ofSeconds(10), () -> finalReportRepository.existsById(room.getId()));

    assertThat(EVALUATION_REQUEST_COUNT).hasValue(1);
    assertThat(evaluationRequest).contains("\"debate_room_id\":" + room.getId());
    assertThat(evaluationRequest).contains("긴급 연락을 위해 스마트폰이 필요합니다.");
    assertThat(evaluationRequest).contains("수업 집중을 위해 사용을 제한해야 합니다.");
    assertThat(teamReportRepository.count()).isEqualTo(2);
    assertThat(individualReportRepository.count()).isEqualTo(2);
    assertThat(transcriptReportRepository.count()).isEqualTo(2);

    sendCompletedCallback(
        negTranscript.getId(), "recording-neg", "job-neg",
        "수업 집중을 위해 사용을 제한해야 합니다.");
    Thread.sleep(300);

    assertThat(EVALUATION_REQUEST_COUNT).hasValue(1);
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

  private static void await(Duration timeout, BooleanSupplier condition)
      throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
      Thread.sleep(50);
    }
    assertThat(condition.getAsBoolean()).isTrue();
  }

  private static HttpServer startAiServer() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext("/internal/ai/v1/evaluations", exchange -> {
        evaluationRequest = new String(
            exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        EVALUATION_REQUEST_COUNT.incrementAndGet();
        respond(exchange, 202, "{\"success\":true,\"data\":{\"jobId\":\"job-auto\"}}");
      });
      server.createContext("/internal/ai/v1/jobs/job-auto", exchange ->
          respond(exchange, 200, jobResponse));
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    if (!CALLBACK_TOKEN.equals(exchange.getRequestHeaders().getFirst("X-Recorder-Token"))) {
      exchange.sendResponseHeaders(401, -1);
      exchange.close();
      return;
    }
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
    exchange.sendResponseHeaders(status, bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }

  private static String completedJob(
      Long roomId, Long affUserId, Long negUserId, Long affTranscriptId, Long negTranscriptId) {
    return """
        {"success":true,"data":{"status":"COMPLETED","result":{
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
        }}}
        """.formatted(roomId, affUserId, affTranscriptId, negUserId, negTranscriptId);
  }
}
