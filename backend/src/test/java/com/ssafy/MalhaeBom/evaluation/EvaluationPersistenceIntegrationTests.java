package com.ssafy.MalhaeBom.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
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
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.report.repository.UserAiReportRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(TestRedisRepositoryConfig.class)
@Transactional
class EvaluationPersistenceIntegrationTests {
  @Autowired EvaluationReportWriter reportWriter;
  @Autowired ObjectMapper objectMapper;
  @Autowired UserRepository userRepository;
  @Autowired LearningGroupRepository groupRepository;
  @Autowired DebateRoomRepository roomRepository;
  @Autowired DebateRoleDefinitionRepository definitionRepository;
  @Autowired DebateRoomRoleRepository roleRepository;
  @Autowired DebateTranscriptRepository transcriptRepository;
  @Autowired TeamReportRepository teamReportRepository;
  @Autowired IndividualReportRepository individualReportRepository;
  @Autowired AiReportCriterionRepository criterionRepository;
  @Autowired TranscriptAiReportRepository transcriptReportRepository;
  @Autowired FinalReportRepository finalReportRepository;
  @Autowired UserAiReportRepository userAiReportRepository;

  @Test
  void storesTeamIndividualUtteranceFinalAndGrowthReportsInH2() throws Exception {
    User user = userRepository.save(new User(101L, 9101L, "student@example.test"));
    LearningGroup group = groupRepository.save(
        new LearningGroup("E2E01", "평가 검증반", "합성 데이터", user.getId()));
    DebateRoom room = roomRepository.save(
        DebateRoom.create("검증 토론", "스마트폰 사용", "CEDA", user.getId(), group.getGroupId()));
    DebateRoleDefinition definition = definitionRepository.save(
        DebateRoleDefinition.create("CEDA", "AFF", "입론", 1, 60));
    DebateRoomRole role = roleRepository.save(
        DebateRoomRole.create(room.getId(), user.getId(), definition.getId()));
    DebateTranscript transcript = DebateTranscript.create(
        role.getId(), LocalDateTime.now().minusMinutes(2), LocalDateTime.now().minusMinutes(1));
    transcript.markCompleted("스마트폰은 긴급 연락에 필요합니다.");
    transcript = transcriptRepository.saveAndFlush(transcript);

    JsonNode evaluation = objectMapper.readTree(evaluationJson(room.getId(), transcript.getId()));
    EvaluationReportWriter.StoredEvaluation stored = reportWriter.save(room.getId(), evaluation);

    assertThat(stored.teamReportCount()).isEqualTo(2);
    assertThat(stored.userIds()).containsExactly(user.getId());
    assertThat(teamReportRepository.count()).isEqualTo(2);
    assertThat(individualReportRepository.count()).isEqualTo(1);
    assertThat(criterionRepository.count()).isEqualTo(3);
    assertThat(transcriptReportRepository.count()).isEqualTo(1);
    assertThat(finalReportRepository.findById(room.getId())).isPresent();

    JsonNode growth = objectMapper.readTree(growthJson(user.getId()));
    assertThat(reportWriter.saveGrowth(user.getId(), growth)).isTrue();
    assertThat(userAiReportRepository.count()).isEqualTo(1);
    assertThat(reportWriter.saveGrowth(user.getId(), growth)).isFalse();
  }

  private String evaluationJson(Long roomId, Long transcriptId) {
    return """
        {
          "debate_room_id": %d,
          "team_reports": [
            {"team_name":"찬성팀","side":"AFF","strategy_summary":"긴급 연락 필요성을 중심으로 주장했다.","priority_improvement":"근거 수치를 보완한다.","criteria":[{"criterion_code":"T1","rating":"strong","observation":"입장이 분명하다.","improvement":"근거를 추가한다."}]},
            {"team_name":"반대팀","side":"NEG","strategy_summary":"수업 집중을 중심으로 반박했다.","priority_improvement":"대안을 구체화한다.","criteria":[{"criterion_code":"T1","rating":"partial","observation":"입장이 드러난다.","improvement":"논지를 연결한다."}]}
          ],
          "individual_reports": [
            {"user_id":101,"priority_improvement":"근거를 구체화한다.","growth_observation":{"schema_version":"growth-observation-v1","rubric_version":"rubric-v1","metrics":[],"context":{}},"criteria":[{"criterion_code":"P1","rating":"strong","observation":"주장이 분명하다.","improvement":"수치를 덧붙인다."}],"utterance_feedbacks":[{"transcript_id":%d,"feedbacks":[{"criterion_code":"P1","quoted_text":"긴급 연락에 필요합니다.","observation":"핵심 주장을 제시했다.","improvement":"사례를 추가한다.","suggested_phrase":"긴급 상황 사례를 함께 제시하겠습니다."}]}]}
          ],
          "transcript_feedbacks": []
        }
        """.formatted(roomId, transcriptId);
  }

  private String growthJson(Long userId) {
    return """
        {
          "status":"ready",
          "current_session_count":3,
          "required_session_count":3,
          "source_individual_report_ids":[1,2,3],
          "public_report":{"user_id":%d,"session_count":3,"window_from":"2026-07-01T10:00:00+09:00","window_to":"2026-08-01T10:00:00+09:00","consistent_strengths_summary":"주장을 꾸준히 제시했습니다.","notable_growth_summary":"근거 연결이 점차 구체화되었습니다.","priority_next_action":"수치와 출처를 덧붙이세요.","overall_summary":"주장 구성은 안정적이며 근거 구체화를 이어가면 좋습니다.","criteria":[],"limitations":[]},
          "audit":{"growth_policy_version":"growth-policy-v1"},
          "input_fingerprint":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        }
        """.formatted(userId);
  }
}
