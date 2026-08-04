package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.ssafy.MalhaeBom.evaluation.EvaluationAiContract.ExecutionResponse;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestRedisRepositoryConfig.class)
@Transactional
class EvaluationFlowIntegrationTests {
  private static final HttpServer AI_SERVER = startAiServer();
  private static volatile String jobResponse;
  private static volatile String evaluationRequest;

  @Autowired EvaluationExecutionService executionService;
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
  @Autowired EntityManager entityManager;

  @DynamicPropertySource
  static void evaluationProperties(DynamicPropertyRegistry registry) {
    registry.add("recorder.ai-base-url",
        () -> "http://127.0.0.1:" + AI_SERVER.getAddress().getPort());
    registry.add("recorder.backend-callback-token", () -> "integration-token");
    registry.add("recorder.result-timeout-seconds", () -> "10");
  }

  @AfterAll
  static void stopServer() {
    AI_SERVER.stop(0);
  }

  @Test
  void sendsCompletedTranscriptsToAiAndPersistsReturnedReports() {
    User affUser = userRepository.save(new User(201L, 9201L, "aff@example.test"));
    User negUser = userRepository.save(new User(202L, 9202L, "neg@example.test"));
    LearningGroup group = groupRepository.save(
        new LearningGroup("FLOW1", "연결 검증반", "합성 데이터", affUser.getId()));
    DebateRoom room = roomRepository.save(
        DebateRoom.create("연결 검증", "교내 스마트폰 사용", "CEDA", affUser.getId(), group.getGroupId()));
    DebateTranscript affTranscript = saveTranscript(room, affUser, "AFF", "찬성 입론", 1,
        "긴급 연락을 위해 스마트폰이 필요합니다.");
    DebateTranscript negTranscript = saveTranscript(room, negUser, "NEG", "반대 입론", 2,
        "수업 집중을 위해 사용을 제한해야 합니다.");
    entityManager.flush();
    entityManager.clear();

    jobResponse = completedJob(room.getId(), affUser.getId(), negUser.getId(),
        affTranscript.getId(), negTranscript.getId());

    ExecutionResponse response = executionService.execute(room.getId());

    assertThat(evaluationRequest).contains("\"debate_room_id\":" + room.getId());
    assertThat(evaluationRequest).contains("\"transcript_id\":" + affTranscript.getId());
    // AI의 Pydantic은 datetime 문자열만 받는다. 숫자 배열로 나가면 422로 거부된다.
    assertThat(evaluationRequest).containsPattern(
        "\"spoken_at\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");
    assertThat(evaluationRequest).doesNotContain("\"spoken_at\":[");
    assertThat(response.teamReportCount()).isEqualTo(2);
    assertThat(response.individualReportCount()).isEqualTo(2);
    assertThat(response.growthGeneratedUserIds()).isEmpty();
    assertThat(teamReportRepository.count()).isEqualTo(2);
    assertThat(individualReportRepository.count()).isEqualTo(2);
    assertThat(transcriptReportRepository.count()).isEqualTo(2);
    assertThat(finalReportRepository.findById(room.getId())).isPresent();
  }

  private DebateTranscript saveTranscript(
      DebateRoom room,
      User user,
      String side,
      String roleName,
      int stageOrder,
      String content) {
    DebateRoleDefinition definition = definitionRepository.save(
        DebateRoleDefinition.create("CEDA", side, roleName, stageOrder, 60));
    DebateRoomRole role = roleRepository.save(
        DebateRoomRole.create(room.getId(), user.getId(), definition.getId()));
    DebateTranscript transcript = DebateTranscript.create(
        role.getId(), LocalDateTime.now().minusMinutes(2), LocalDateTime.now().minusMinutes(1));
    transcript.markCompleted(content);
    return transcriptRepository.save(transcript);
  }

  private static HttpServer startAiServer() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext("/internal/ai/v1/evaluations", exchange -> {
        evaluationRequest = new String(
            exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        respond(exchange, 202, "{\"success\":true,\"data\":{\"jobId\":\"job-1\"}}");
      });
      server.createContext("/internal/ai/v1/jobs/job-1", exchange ->
          respond(exchange, 200, jobResponse));
      server.start();
      return server;
    } catch (IOException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    if (!"integration-token".equals(exchange.getRequestHeaders().getFirst("X-Recorder-Token"))) {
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

  private String completedJob(
      Long roomId, Long affUserId, Long negUserId, Long affTranscriptId, Long negTranscriptId) {
    return """
        {"success":true,"data":{"status":"COMPLETED","result":{
          "debate_room_id":%d,
          "team_reports":[
            {"team_name":"찬성팀","side":"AFF","strategy_summary":"긴급 연락 필요성을 중심으로 논지를 전개했다.","priority_improvement":"근거를 구체화한다.","criteria":[{"criterion_code":"T1","rating":"strong","observation":"입장이 분명하다.","improvement":"수치를 추가한다."}]},
            {"team_name":"반대팀","side":"NEG","strategy_summary":"수업 집중을 중심으로 논지를 전개했다.","priority_improvement":"대안을 구체화한다.","criteria":[{"criterion_code":"T1","rating":"partial","observation":"입장이 드러난다.","improvement":"논지를 연결한다."}]}
          ],
          "individual_reports":[
            {"user_id":%d,"priority_improvement":"근거를 구체화한다.","growth_observation":{"metrics":[]},"criteria":[{"criterion_code":"P1","rating":"strong","observation":"주장이 분명하다.","improvement":"사례를 추가한다."}],"utterance_feedbacks":[{"transcript_id":%d,"feedbacks":[{"criterion_code":"P1","quoted_text":"긴급 연락을 위해","observation":"핵심 주장을 제시했다.","improvement":"사례를 추가한다.","suggested_phrase":"긴급 상황 사례를 덧붙이겠습니다."}]}]},
            {"user_id":%d,"priority_improvement":"대안을 구체화한다.","growth_observation":{"metrics":[]},"criteria":[{"criterion_code":"P1","rating":"partial","observation":"입장이 드러난다.","improvement":"대안을 추가한다."}],"utterance_feedbacks":[{"transcript_id":%d,"feedbacks":[{"criterion_code":"P1","quoted_text":"사용을 제한해야","observation":"반대 입장을 제시했다.","improvement":"허용 범위를 제안한다.","suggested_phrase":"수업 외 시간에는 허용할 수 있습니다."}]}]}
          ],
          "transcript_feedbacks":[]
        }}}
        """.formatted(roomId, affUserId, affTranscriptId, negUserId, negTranscriptId);
  }
}
