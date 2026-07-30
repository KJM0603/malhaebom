package com.ssafy.MalhaeBom.student.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoleDefinition;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.report.repository.UserAiReportRepository;
import com.ssafy.MalhaeBom.student.dto.StudentDebateDetailResponse;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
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
            userAiReportRepository);
  }

  @Test
  void studentProfileContainsLatestOverallEvaluationAndRecentDebates() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole role = role(30L, 40L, 1L);
    UserAiReport overall = mock(UserAiReport.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findAllByUserIdOrderByDebateRoomCreatedAtDesc(20L))
        .thenReturn(List.of(role));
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
  void debateDetailContainsTranscriptAiReports() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    DebateRoomRole role = role(30L, 40L, 1L);
    DebateTranscript transcript = mock(DebateTranscript.class);
    TranscriptAiReport report = mock(TranscriptAiReport.class);
    AiReportCriterion criterion = mock(AiReportCriterion.class);
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(student));
    when(debateRoomRoleRepository.findByUserIdAndDebateRoomId(20L, 40L))
        .thenReturn(Optional.of(role));
    when(debateTranscriptRepository.findAllByDebateRoomRoleIdOrderBySpokenAtAsc(30L))
        .thenReturn(List.of(transcript));
    when(transcript.getId()).thenReturn(60L);
    when(transcript.getTranscriptContent()).thenReturn("합성 발언 기록");
    when(transcriptAiReportRepository.findAllByTranscriptIdOrderByCreatedAtAsc(60L))
        .thenReturn(List.of(report));
    when(report.getId()).thenReturn(70L);
    when(report.getReportCriterion()).thenReturn(criterion);
    when(criterion.getCriterionCode()).thenReturn("P1");

    StudentDebateDetailResponse response = service.getMyDebate(40L);

    assertThat(response.transcripts()).hasSize(1);
    assertThat(response.transcripts().get(0).content()).isEqualTo("합성 발언 기록");
    assertThat(response.transcripts().get(0).aiReports().get(0).criterionCode()).isEqualTo("P1");
    verify(transcriptAiReportRepository).findAllByTranscriptIdOrderByCreatedAtAsc(60L);
  }

  private User user(Long id, UserRole role) {
    User user = new User(id, id + 1_000L, "user-" + id + "@example.com");
    user.completeOnboarding("테스트 사용자", 1, role);
    return user;
  }

  private DebateRoomRole role(Long roleId, Long roomId, Long groupId) {
    DebateRoomRole role = mock(DebateRoomRole.class);
    DebateRoom room = mock(DebateRoom.class);
    DebateRoleDefinition definition = mock(DebateRoleDefinition.class);
    LearningGroup group = mock(LearningGroup.class);
    lenient().when(role.getId()).thenReturn(roleId);
    when(role.getDebateRoomId()).thenReturn(roomId);
    when(role.getDebateRoom()).thenReturn(room);
    when(role.getDebateRoleDefinition()).thenReturn(definition);
    lenient().when(room.getGroupId()).thenReturn(groupId);
    lenient().when(room.getGroup()).thenReturn(group);
    lenient().when(group.getGroupName()).thenReturn("우리 반");
    when(room.getRoomName()).thenReturn("토론방");
    when(room.getDebateTopic()).thenReturn("토론 주제");
    when(room.getDebateType()).thenReturn("CEDA");
    when(definition.getTeamSide()).thenReturn("찬성");
    when(definition.getRoleName()).thenReturn("입론");
    return role;
  }
}
