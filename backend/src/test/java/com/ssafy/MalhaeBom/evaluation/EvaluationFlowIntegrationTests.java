package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestRedisRepositoryConfig.class)
@Transactional
class EvaluationFlowIntegrationTests {

  @Autowired EvaluationRequestFactory requestFactory;
  @Autowired EvaluationResultListener resultListener;
  @Autowired @Qualifier("evaluationObjectMapper") ObjectMapper evaluationObjectMapper;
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
  @MockitoBean RabbitTemplate rabbitTemplate;

  @Test
  void serializesAiContractAndPersistsReturnedReports() throws Exception {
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

    // 발행 메시지는 기존 HTTP 본문과 같은 snake_case·ISO 날짜 계약을 유지해야 한다.
    String published = evaluationObjectMapper.writeValueAsString(
        new EvaluationRequestMessage(room.getId(), Instant.now(), requestFactory.create(room.getId())));
    assertThat(published).contains("\"debate_room_id\":" + room.getId());
    assertThat(published).contains("\"transcript_id\":" + affTranscript.getId());
    // AI의 Pydantic은 datetime 문자열만 받는다. 숫자 배열로 나가면 422로 거부된다.
    assertThat(published).containsPattern(
        "\"spoken_at\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");
    assertThat(published).doesNotContain("\"spoken_at\":[");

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
    assertThat(finalReportRepository.findById(room.getId())).isPresent();
    // 개인 리포트가 3건 미만인 사용자는 성장 리포트 요청을 발행하지 않는다.
    verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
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

  private String completedResult(
      Long roomId, Long affUserId, Long negUserId, Long affTranscriptId, Long negTranscriptId) {
    return """
        {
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
        }
        """.formatted(roomId, affUserId, affTranscriptId, negUserId, negTranscriptId);
  }
}
