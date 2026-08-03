package com.ssafy.MalhaeBom.student.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.domain.AiReport;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.report.repository.UserAiReportRepository;
import com.ssafy.MalhaeBom.student.dto.EvaluationStatus;
import com.ssafy.MalhaeBom.student.dto.StudentDebateDetailResponse;
import com.ssafy.MalhaeBom.student.dto.StudentEvaluationResponse;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudentHistoryServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private UserRepository userRepository;
  @Mock private LearningGroupRepository learningGroupRepository;
  @Mock private GroupMemberRepository groupMemberRepository;
  @Mock private DebateRoomRoleRepository debateRoomRoleRepository;
  @Mock private DebateTranscriptRepository debateTranscriptRepository;
  @Mock private IndividualReportRepository individualReportRepository;
  @Mock private AiReportCriterionRepository aiReportCriterionRepository;
  @Mock private TranscriptAiReportRepository transcriptAiReportRepository;
  @Mock private UserAiReportRepository userAiReportRepository;
  @Mock private TeamReportRepository teamReportRepository;
  @Mock private FinalReportRepository finalReportRepository;

  private StudentHistoryService service;

  @BeforeEach
  void setUp() {
    service =
        new StudentHistoryService(
            currentUserIdProvider,
            userRepository,
            learningGroupRepository,
            groupMemberRepository,
            debateRoomRoleRepository,
            debateTranscriptRepository,
            individualReportRepository,
            aiReportCriterionRepository,
            transcriptAiReportRepository,
            userAiReportRepository,
            teamReportRepository,
            finalReportRepository);
  }

  @Test
  void studentProfileContainsLatestOverallEvaluationAndRecentDebates() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole role = role(30L, 40L, 1L);
    DebateRoomRole secondRoleInSameRoom = role(31L, 40L, 1L);
    UserAiReport overall = mock(UserAiReport.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdOrderByDebateRoomCreatedAtDesc(20L))
        .thenReturn(List.of(role, secondRoleInSameRoom));
    when(userAiReportRepository.findFirstByUserIdOrderByCreatedAtDesc(20L))
        .thenReturn(Optional.of(overall));
    when(overall.getId()).thenReturn(50L);
    when(overall.getContent()).thenReturn("전체 성장 평가");
    when(overall.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 7, 29, 12, 0));

    StudentProfileResponse response = service.getMyProfile();

    assertThat(response.studentId()).isEqualTo(20L);
    assertThat(response.overallEvaluation().content()).isEqualTo("전체 성장 평가");
    assertThat(response.debates()).extracting(StudentProfileResponse.DebateHistoryResponse::debateRoomId)
        .containsExactly(40L);
  }

  @Test
  void teacherCannotReadStudentOutsideManagedGroup() {
    User teacher = user(10L, UserRole.ROLE_TEACHER);
    LearningGroup group = mock(LearningGroup.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(10L);
    when(userRepository.findById(10L)).thenReturn(Optional.of(teacher));
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group));
    when(group.getOwnerUserId()).thenReturn(99L);

    assertThatThrownBy(() -> service.getStudentProfile(1L, 20L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
  }

  @Test
  void debateDetailContainsEveryParticipantButOnlyOwnAiReports() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole myRole = speaker(role(30L, 40L, 1L), 20L, "최유나", "AFF", "입론");
    DebateRoomRole opponentRole = speaker(role(31L, 40L, 1L), 21L, "김상대", "NEG", "반론");
    DebateTranscript myTranscript = transcript(60L, 30L, "내 발언", LocalDateTime.of(2026, 7, 29, 12, 1));
    DebateTranscript opponentTranscript =
        transcript(61L, 31L, "먼저 한 발언", LocalDateTime.of(2026, 7, 29, 12, 0));
    TranscriptAiReport report = mock(TranscriptAiReport.class);
    AiReportCriterion criterion = mock(AiReportCriterion.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdAndDebateRoomIdOrderByIdAsc(20L, 40L))
        .thenReturn(List.of(myRole));
    when(debateRoomRoleRepository.findAllByDebateRoomId(40L))
        .thenReturn(List.of(myRole, opponentRole));
    when(debateTranscriptRepository.findAllByDebateRoomRoleIdIn(Set.of(30L, 31L)))
        .thenReturn(List.of(myTranscript, opponentTranscript));
    when(transcriptAiReportRepository.findAllByTranscriptIdOrderByCreatedAtAsc(60L))
        .thenReturn(List.of(report));
    when(report.getId()).thenReturn(70L);
    when(report.getReportCriterion()).thenReturn(criterion);
    when(criterion.getCriterionCode()).thenReturn("P1");

    StudentDebateDetailResponse response = service.getMyDebate(40L);

    assertThat(response.transcripts())
        .extracting(StudentDebateDetailResponse.TranscriptResponse::content)
        .containsExactly("먼저 한 발언", "내 발언");
    assertThat(response.transcripts().get(0))
        .satisfies(
            other -> {
              assertThat(other.userId()).isEqualTo(21L);
              assertThat(other.name()).isEqualTo("김상대");
              assertThat(other.teamSide()).isEqualTo("NEG");
              assertThat(other.roleName()).isEqualTo("반론");
              assertThat(other.aiReports()).isEmpty();
            });
    assertThat(response.transcripts().get(1).userId()).isEqualTo(20L);
    assertThat(response.transcripts().get(1).aiReports().get(0).criterionCode()).isEqualTo("P1");
    assertThat(response.evaluationStatus()).isEqualTo(EvaluationStatus.NOT_STARTED);
    verify(transcriptAiReportRepository).findAllByTranscriptIdOrderByCreatedAtAsc(60L);
    verify(transcriptAiReportRepository, never()).findAllByTranscriptIdOrderByCreatedAtAsc(61L);
  }

  @Test
  void debateDetailContainsBothTeamReportsWithCriteria() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole myRole = speaker(role(30L, 40L, 1L), 20L, "최유나", "AFF", "입론");
    IndividualReport individualReport = mock(IndividualReport.class);
    AiReport aiReport = mock(AiReport.class);
    AiReportCriterion teamCriterion = mock(AiReportCriterion.class);
    TeamReport affReport = teamReport(31L, "찬성 팀", "AFF");
    TeamReport negReport = teamReport(32L, "반대 팀", "NEG");
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdAndDebateRoomIdOrderByIdAsc(20L, 40L))
        .thenReturn(List.of(myRole));
    when(debateRoomRoleRepository.findAllByDebateRoomId(40L)).thenReturn(List.of(myRole));
    when(debateTranscriptRepository.findAllByDebateRoomRoleIdIn(Set.of(30L))).thenReturn(List.of());
    when(individualReportRepository.findByUserIdAndReportDebateRoomId(20L, 40L))
        .thenReturn(Optional.of(individualReport));
    when(individualReport.getReportId()).thenReturn(33L);
    when(individualReport.getPriorityImprovement()).thenReturn("근거 보강");
    when(individualReport.getReport()).thenReturn(aiReport);
    when(aiReport.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 7, 29, 13, 0));
    when(finalReportRepository.existsById(40L)).thenReturn(true);
    when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(40L))
        .thenReturn(List.of(affReport, negReport));
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(31L))
        .thenReturn(List.of(teamCriterion));
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(32L))
        .thenReturn(List.of());
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(33L))
        .thenReturn(List.of());
    when(teamCriterion.getCriterionCode()).thenReturn("T1");

    StudentDebateDetailResponse response = service.getMyDebate(40L);

    assertThat(response.evaluationStatus()).isEqualTo(EvaluationStatus.COMPLETED);
    assertThat(response.personalEvaluation().priorityImprovement()).isEqualTo("근거 보강");
    assertThat(response.teamEvaluations())
        .extracting(StudentTeamEvaluationResponse::side)
        .containsExactly("AFF", "NEG");
    assertThat(response.teamEvaluations().get(0).criteria())
        .extracting(StudentEvaluationResponse.CriterionResponse::criterionCode)
        .containsExactly("T1");
    assertThat(response.teamEvaluations().get(1).criteria()).isEmpty();
  }

  @Test
  void debateDetailReportsFailedWhenAnyTranscriptFailed() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole myRole = speaker(role(30L, 40L, 1L), 20L, "최유나", "AFF", "입론");
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdAndDebateRoomIdOrderByIdAsc(20L, 40L))
        .thenReturn(List.of(myRole));
    when(debateRoomRoleRepository.findAllByDebateRoomId(40L)).thenReturn(List.of(myRole));
    when(debateTranscriptRepository.findAllByDebateRoomRoleIdIn(Set.of(30L))).thenReturn(List.of());
    when(finalReportRepository.existsById(40L)).thenReturn(false);
    when(debateTranscriptRepository.countByDebateRoomIdAndStatus(
            40L, DebateTranscriptStatus.FAILED))
        .thenReturn(1L);

    StudentDebateDetailResponse response = service.getMyDebate(40L);

    assertThat(response.evaluationStatus()).isEqualTo(EvaluationStatus.FAILED);
    assertThat(response.teamEvaluations()).isEmpty();
    assertThat(response.personalEvaluation()).isNull();
  }

  @Test
  void debateDetailReportsInProgressWhenDebateEndedWithoutFinalReport() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole myRole = speaker(role(30L, 40L, 1L), 20L, "최유나", "AFF", "입론");
    lenient()
        .when(myRole.getDebateRoom().getEndedAt())
        .thenReturn(LocalDateTime.of(2026, 7, 29, 12, 30));
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdAndDebateRoomIdOrderByIdAsc(20L, 40L))
        .thenReturn(List.of(myRole));
    when(debateRoomRoleRepository.findAllByDebateRoomId(40L)).thenReturn(List.of(myRole));
    when(debateTranscriptRepository.findAllByDebateRoomRoleIdIn(Set.of(30L))).thenReturn(List.of());
    when(finalReportRepository.existsById(40L)).thenReturn(false);
    when(debateTranscriptRepository.countByDebateRoomIdAndStatus(
            40L, DebateTranscriptStatus.FAILED))
        .thenReturn(0L);

    assertThat(service.getMyDebate(40L).evaluationStatus())
        .isEqualTo(EvaluationStatus.IN_PROGRESS);
  }

  private User user(Long id, UserRole role) {
    User user = new User(id, id + 1_000L, "user-" + id + "@example.com");
    user.completeOnboarding("테스트 사용자", 1, role);
    return user;
  }

  private DebateRoomRole speaker(
      DebateRoomRole role, Long userId, String realName, String teamSide, String roleName) {
    User speaker = mock(User.class);
    lenient().when(speaker.getRealName()).thenReturn(realName);
    lenient().when(role.getUserId()).thenReturn(userId);
    lenient().when(role.getUser()).thenReturn(speaker);
    lenient().when(role.getDebateRoleDefinition().getTeamSide()).thenReturn(teamSide);
    lenient().when(role.getDebateRoleDefinition().getRoleName()).thenReturn(roleName);
    return role;
  }

  private DebateTranscript transcript(
      Long transcriptId, Long roleId, String content, LocalDateTime spokenAt) {
    DebateTranscript transcript = mock(DebateTranscript.class);
    lenient().when(transcript.getId()).thenReturn(transcriptId);
    lenient().when(transcript.getDebateRoomRoleId()).thenReturn(roleId);
    lenient().when(transcript.getTranscriptContent()).thenReturn(content);
    lenient().when(transcript.getSpokenAt()).thenReturn(spokenAt);
    return transcript;
  }

  private TeamReport teamReport(Long reportId, String teamName, String side) {
    TeamReport report = mock(TeamReport.class);
    lenient().when(report.getReportId()).thenReturn(reportId);
    lenient().when(report.getTeamName()).thenReturn(teamName);
    lenient().when(report.getSide()).thenReturn(side);
    lenient().when(report.getStrategySummary()).thenReturn(side + " 전략 요약");
    lenient().when(report.getPriorityImprovement()).thenReturn(side + " 우선 개선점");
    return report;
  }

  private DebateRoomRole role(Long roleId, Long roomId, Long groupId) {
    DebateRoomRole role = mock(DebateRoomRole.class);
    DebateRoom room = mock(DebateRoom.class);
    DebateRoleDefinition definition = mock(DebateRoleDefinition.class);
    LearningGroup group = mock(LearningGroup.class);
    lenient().when(role.getId()).thenReturn(roleId);
    lenient().when(role.getDebateRoomId()).thenReturn(roomId);
    lenient().when(role.getDebateRoom()).thenReturn(room);
    lenient().when(role.getDebateRoleDefinition()).thenReturn(definition);
    lenient().when(room.getGroupId()).thenReturn(groupId);
    lenient().when(room.getGroup()).thenReturn(group);
    lenient().when(group.getGroupName()).thenReturn("우리 반");
    lenient().when(room.getRoomName()).thenReturn("토론방");
    lenient().when(room.getDebateTopic()).thenReturn("토론 주제");
    lenient().when(room.getDebateType()).thenReturn("CEDA");
    lenient().when(definition.getTeamSide()).thenReturn("찬성");
    lenient().when(definition.getRoleName()).thenReturn("입론");
    return role;
  }
}
