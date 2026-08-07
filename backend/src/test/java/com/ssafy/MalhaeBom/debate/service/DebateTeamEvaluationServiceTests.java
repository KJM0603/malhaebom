package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.dto.response.DebateTeamEvaluationRes;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.FinalReportRepository;
import com.ssafy.MalhaeBom.report.repository.TeamReportRepository;
import com.ssafy.MalhaeBom.student.dto.EvaluationStatus;
import com.ssafy.MalhaeBom.student.dto.StudentEvaluationResponse;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DebateTeamEvaluationServiceTests {

  private static final Long ROOM_ID = 300L;
  private static final Long USER_ID = 10L;

  @Mock private CurrentUserIdProvider currentUserIdProvider;
  @Mock private DebateRoomAccessService debateRoomAccessService;
  @Mock private DebateRoomRepository debateRoomRepository;
  @Mock private DebateTranscriptRepository debateTranscriptRepository;
  @Mock private TeamReportRepository teamReportRepository;
  @Mock private AiReportCriterionRepository aiReportCriterionRepository;
  @Mock private FinalReportRepository finalReportRepository;

  private DebateTeamEvaluationService service;

  @BeforeEach
  void setUp() {
    service =
        new DebateTeamEvaluationService(
            currentUserIdProvider,
            debateRoomAccessService,
            debateRoomRepository,
            debateTranscriptRepository,
            new TeamEvaluationAssembler(teamReportRepository, aiReportCriterionRepository),
            finalReportRepository);
  }

  @Test
  void returnsRoomMetaAndBothTeamEvaluationsWhenEvaluationCompleted() {
    DebateRoom room = room(LocalDateTime.of(2026, 7, 22, 13, 30));
    List<TeamReport> teamReports =
        List.of(teamReport(31L, "찬성 팀", "AFF"), teamReport(32L, "반대 팀", "NEG"));
    List<AiReportCriterion> affCriteria = List.of(criterion(301L, "T1"));
    grantAccess();
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));
    when(finalReportRepository.existsById(ROOM_ID)).thenReturn(true);
    when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
        .thenReturn(teamReports);
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(31L))
        .thenReturn(affCriteria);
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(32L))
        .thenReturn(List.of());

    DebateTeamEvaluationRes response = service.getTeamEvaluations(ROOM_ID);

    assertThat(response.debateRoomId()).isEqualTo(ROOM_ID);
    assertThat(response.roomName()).isEqualTo("스마트폰 사용 토론");
    assertThat(response.debateTopic()).isEqualTo("학교에서 스마트폰 사용을 허용해야 한다");
    assertThat(response.debateType()).isEqualTo("의회식");
    assertThat(response.endedAt()).isEqualTo(LocalDateTime.of(2026, 7, 22, 13, 30));
    assertThat(response.evaluationStatus()).isEqualTo(EvaluationStatus.COMPLETED);
    assertThat(response.teamEvaluations())
        .extracting(StudentTeamEvaluationResponse::side)
        .containsExactly("AFF", "NEG");
    assertThat(response.teamEvaluations().get(0).criteria())
        .extracting(StudentEvaluationResponse.CriterionResponse::criterionCode)
        .containsExactly("T1");
    assertThat(response.teamEvaluations().get(1).criteria()).isEmpty();
  }

  @Test
  void reportsInProgressWithoutTeamEvaluationsWhileDebateEndedBeforeFinalReport() {
    DebateRoom room = room(LocalDateTime.of(2026, 7, 22, 13, 30));
    grantAccess();
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));
    when(finalReportRepository.existsById(ROOM_ID)).thenReturn(false);
    when(debateTranscriptRepository.countByDebateRoomIdAndStatus(
            ROOM_ID, DebateTranscriptStatus.FAILED))
        .thenReturn(0L);
    when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
        .thenReturn(List.of());

    DebateTeamEvaluationRes response = service.getTeamEvaluations(ROOM_ID);

    assertThat(response.evaluationStatus()).isEqualTo(EvaluationStatus.IN_PROGRESS);
    assertThat(response.teamEvaluations()).isEmpty();
  }

  @Test
  void reportsFailedWhenAnyTranscriptFailed() {
    DebateRoom room = room(LocalDateTime.of(2026, 7, 22, 13, 30));
    grantAccess();
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));
    when(finalReportRepository.existsById(ROOM_ID)).thenReturn(false);
    when(debateTranscriptRepository.countByDebateRoomIdAndStatus(
            ROOM_ID, DebateTranscriptStatus.FAILED))
        .thenReturn(1L);
    when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
        .thenReturn(List.of());

    assertThat(service.getTeamEvaluations(ROOM_ID).evaluationStatus())
        .isEqualTo(EvaluationStatus.FAILED);
  }

  @Test
  void reportsNotStartedWhileDebateHasNotEnded() {
    DebateRoom room = room(null);
    grantAccess();
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));
    when(finalReportRepository.existsById(ROOM_ID)).thenReturn(false);
    when(debateTranscriptRepository.countByDebateRoomIdAndStatus(
            ROOM_ID, DebateTranscriptStatus.FAILED))
        .thenReturn(0L);
    when(teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID))
        .thenReturn(List.of());

    assertThat(service.getTeamEvaluations(ROOM_ID).evaluationStatus())
        .isEqualTo(EvaluationStatus.NOT_STARTED);
  }

  @Test
  void rejectsMissingRoomWithNotFound() {
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getTeamEvaluations(ROOM_ID))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ROOM_NOT_FOUND));
    verify(debateRoomAccessService, never()).canAccess(ROOM_ID, USER_ID);
  }

  /** 삭제된 방은 권한과 무관하게 없는 것으로 취급한다. */
  @Test
  void rejectsDeletedRoomWithNotFound() {
    DebateRoom room = room(LocalDateTime.of(2026, 7, 22, 13, 30));
    when(room.getDeletedAt()).thenReturn(LocalDateTime.of(2026, 7, 23, 9, 0));
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));

    assertThatThrownBy(() -> service.getTeamEvaluations(ROOM_ID))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception ->
                assertThat(exception.errorCode()).isEqualTo(ErrorCode.DEBATE_ROOM_NOT_FOUND));
  }

  @Test
  void rejectsUserOutsideDebateRoomGroupWithForbidden() {
    DebateRoom room = room(LocalDateTime.of(2026, 7, 22, 13, 30));
    when(debateRoomRepository.findById(ROOM_ID)).thenReturn(Optional.of(room));
    when(currentUserIdProvider.currentUserId()).thenReturn(USER_ID);
    when(debateRoomAccessService.canAccess(ROOM_ID, USER_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.getTeamEvaluations(ROOM_ID))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verify(teamReportRepository, never()).findAllByReportDebateRoomIdOrderBySideAsc(ROOM_ID);
  }

  private void grantAccess() {
    when(currentUserIdProvider.currentUserId()).thenReturn(USER_ID);
    when(debateRoomAccessService.canAccess(ROOM_ID, USER_ID)).thenReturn(true);
  }

  private DebateRoom room(LocalDateTime endedAt) {
    DebateRoom room = mock(DebateRoom.class);
    lenient().when(room.getId()).thenReturn(ROOM_ID);
    lenient().when(room.getRoomName()).thenReturn("스마트폰 사용 토론");
    lenient().when(room.getDebateTopic()).thenReturn("학교에서 스마트폰 사용을 허용해야 한다");
    lenient().when(room.getDebateType()).thenReturn("의회식");
    lenient().when(room.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 7, 22, 13, 0));
    lenient().when(room.getEndedAt()).thenReturn(endedAt);
    return room;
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

  private AiReportCriterion criterion(Long criterionId, String criterionCode) {
    AiReportCriterion criterion = mock(AiReportCriterion.class);
    lenient().when(criterion.getId()).thenReturn(criterionId);
    lenient().when(criterion.getCriterionCode()).thenReturn(criterionCode);
    lenient().when(criterion.getSpeechScore()).thenReturn("잘함");
    lenient().when(criterion.getObservation()).thenReturn(criterionCode + " 관찰");
    lenient().when(criterion.getImprovement()).thenReturn(criterionCode + " 개선점");
    return criterion;
  }
}
