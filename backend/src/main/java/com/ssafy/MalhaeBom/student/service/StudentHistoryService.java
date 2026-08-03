package com.ssafy.MalhaeBom.student.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscriptStatus;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentHistoryService {

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final LearningGroupRepository learningGroupRepository;
  private final GroupMemberRepository groupMemberRepository;
  private final DebateRoomRoleRepository debateRoomRoleRepository;
  private final DebateTranscriptRepository debateTranscriptRepository;
  private final IndividualReportRepository individualReportRepository;
  private final AiReportCriterionRepository aiReportCriterionRepository;
  private final TranscriptAiReportRepository transcriptAiReportRepository;
  private final UserAiReportRepository userAiReportRepository;
  private final TeamReportRepository teamReportRepository;
  private final FinalReportRepository finalReportRepository;

  public StudentHistoryService(
      CurrentUserIdProvider currentUserIdProvider,
      UserRepository userRepository,
      LearningGroupRepository learningGroupRepository,
      GroupMemberRepository groupMemberRepository,
      DebateRoomRoleRepository debateRoomRoleRepository,
      DebateTranscriptRepository debateTranscriptRepository,
      IndividualReportRepository individualReportRepository,
      AiReportCriterionRepository aiReportCriterionRepository,
      TranscriptAiReportRepository transcriptAiReportRepository,
      UserAiReportRepository userAiReportRepository,
      TeamReportRepository teamReportRepository,
      FinalReportRepository finalReportRepository) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.userRepository = userRepository;
    this.learningGroupRepository = learningGroupRepository;
    this.groupMemberRepository = groupMemberRepository;
    this.debateRoomRoleRepository = debateRoomRoleRepository;
    this.debateTranscriptRepository = debateTranscriptRepository;
    this.individualReportRepository = individualReportRepository;
    this.aiReportCriterionRepository = aiReportCriterionRepository;
    this.transcriptAiReportRepository = transcriptAiReportRepository;
    this.userAiReportRepository = userAiReportRepository;
    this.teamReportRepository = teamReportRepository;
    this.finalReportRepository = finalReportRepository;
  }

  @Transactional(readOnly = true)
  public StudentProfileResponse getMyProfile() {
    User student = requireCurrentUser(UserRole.ROLE_STUDENT);
    List<DebateRoomRole> roles =
        debateRoomRoleRepository.findAllByUserIdOrderByDebateRoomCreatedAtDesc(student.getId());
    return toProfile(student, roles);
  }

  @Transactional(readOnly = true)
  public StudentProfileResponse getStudentProfile(Long groupId, Long studentId) {
    requireManagedStudent(groupId, studentId);
    User student = requireVisibleStudent(studentId);
    List<DebateRoomRole> roles =
        debateRoomRoleRepository
            .findAllByUserIdAndDebateRoomGroupIdOrderByDebateRoomCreatedAtDesc(studentId, groupId);
    return toProfile(student, roles);
  }

  @Transactional(readOnly = true)
  public StudentDebateDetailResponse getMyDebate(Long debateRoomId) {
    User student = requireCurrentUser(UserRole.ROLE_STUDENT);
    return getDebate(student.getId(), debateRoomId, null);
  }

  @Transactional(readOnly = true)
  public StudentDebateDetailResponse getStudentDebate(
      Long groupId, Long studentId, Long debateRoomId) {
    requireManagedStudent(groupId, studentId);
    requireVisibleStudent(studentId);
    return getDebate(studentId, debateRoomId, groupId);
  }

  private StudentProfileResponse toProfile(User student, List<DebateRoomRole> roles) {
    List<StudentProfileResponse.DebateHistoryResponse> debates =
        distinctDebateRoles(roles).stream()
            .map(
                role ->
                    StudentProfileResponse.DebateHistoryResponse.from(
                        role, getEvaluation(student.getId(), role.getDebateRoomId())))
            .toList();
    return StudentProfileResponse.from(
        student,
        userAiReportRepository.findFirstByUserIdOrderByCreatedAtDesc(student.getId()).orElse(null),
        debates);
  }

  private StudentDebateDetailResponse getDebate(
      Long studentId, Long debateRoomId, Long requiredGroupId) {
    List<DebateRoomRole> roles =
        debateRoomRoleRepository
            .findAllByUserIdAndDebateRoomIdOrderByIdAsc(studentId, debateRoomId);
    if (roles.isEmpty()) {
      throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    }
    DebateRoomRole representativeRole = roles.get(0);
    if (requiredGroupId != null
        && !requiredGroupId.equals(representativeRole.getDebateRoom().getGroupId())) {
      throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    }

    return StudentDebateDetailResponse.from(
        representativeRole,
        resolveEvaluationStatus(representativeRole),
        getTeamEvaluations(debateRoomId),
        getEvaluation(studentId, debateRoomId),
        getTranscripts(studentId, debateRoomId));
  }

  /**
   * 토론방 전체 참가자의 발언을 시간순으로 모은다. 조회 대상 학생의 발언에만 aiReports 를 채우고 나머지는 빈 목록으로 둔다.
   */
  private List<StudentDebateDetailResponse.TranscriptResponse> getTranscripts(
      Long studentId, Long debateRoomId) {
    Map<Long, DebateRoomRole> rolesById =
        debateRoomRoleRepository.findAllByDebateRoomId(debateRoomId).stream()
            .collect(
                Collectors.toMap(
                    DebateRoomRole::getId,
                    Function.identity(),
                    (first, duplicate) -> first,
                    LinkedHashMap::new));
    return debateTranscriptRepository.findAllByDebateRoomRoleIdIn(rolesById.keySet()).stream()
        .sorted(
            Comparator.comparing(DebateTranscript::getSpokenAt)
                .thenComparing(DebateTranscript::getId))
        .map(
            transcript -> {
              DebateRoomRole speakerRole = rolesById.get(transcript.getDebateRoomRoleId());
              boolean ownTranscript = studentId.equals(speakerRole.getUserId());
              return StudentDebateDetailResponse.TranscriptResponse.from(
                  transcript,
                  speakerRole,
                  ownTranscript
                      ? transcriptAiReportRepository.findAllByTranscriptIdOrderByCreatedAtAsc(
                          transcript.getId())
                      : List.of());
            })
        .toList();
  }

  private List<StudentTeamEvaluationResponse> getTeamEvaluations(Long debateRoomId) {
    return teamReportRepository.findAllByReportDebateRoomIdOrderBySideAsc(debateRoomId).stream()
        .map(
            report ->
                StudentTeamEvaluationResponse.from(
                    report,
                    aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(
                        report.getReportId())))
        .toList();
  }

  /**
   * 평가 상태 컬럼이 따로 없으므로 파생한다. 팀/개인 리포트는 final_report 와 한 트랜잭션에서 저장되므로 final_report 를
   * 완료 마커로 쓴다. 평가는 방의 전사가 모두 COMPLETED 여야 트리거되니, 실패한 전사가 있으면 재전사 전까지 리포트가 생기지
   * 않는다.
   */
  private EvaluationStatus resolveEvaluationStatus(DebateRoomRole role) {
    Long debateRoomId = role.getDebateRoomId();
    if (finalReportRepository.existsById(debateRoomId)) {
      return EvaluationStatus.COMPLETED;
    }
    long failedTranscripts =
        debateTranscriptRepository.countByDebateRoomIdAndStatus(
            debateRoomId, DebateTranscriptStatus.FAILED);
    if (failedTranscripts > 0) {
      return EvaluationStatus.FAILED;
    }
    return role.getDebateRoom().getEndedAt() == null
        ? EvaluationStatus.NOT_STARTED
        : EvaluationStatus.IN_PROGRESS;
  }

  private List<DebateRoomRole> distinctDebateRoles(List<DebateRoomRole> roles) {
    Map<Long, DebateRoomRole> firstRoleByRoom = new LinkedHashMap<>();
    roles.forEach(role -> firstRoleByRoom.putIfAbsent(role.getDebateRoomId(), role));
    return List.copyOf(firstRoleByRoom.values());
  }

  private StudentEvaluationResponse getEvaluation(Long userId, Long debateRoomId) {
    return individualReportRepository
        .findByUserIdAndReportDebateRoomId(userId, debateRoomId)
        .map(this::toEvaluation)
        .orElse(null);
  }

  private StudentEvaluationResponse toEvaluation(IndividualReport report) {
    return StudentEvaluationResponse.from(
        report,
        aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(report.getReportId()));
  }

  private void requireManagedStudent(Long groupId, Long studentId) {
    User teacher = requireCurrentUser(UserRole.ROLE_TEACHER);
    LearningGroup group =
        learningGroupRepository
            .findById(groupId)
            .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));
    if (!teacher.getId().equals(group.getOwnerUserId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    if (!groupMemberRepository.existsById(new GroupMemberId(studentId, groupId))) {
      throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    }
  }

  private User requireCurrentUser(UserRole role) {
    User user = findActiveUser(currentUserIdProvider.currentUserId());
    if (user.getRole() != role) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
    return user;
  }

  /** 로그인한 본인 확인용. 탈퇴 계정이면 인증 오류로 끊는다. */
  private User findActiveUser(Long userId) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (user.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    return user;
  }

  /**
   * 교사가 열람하는 학생 확인용. 탈퇴 계정은 없는 것으로 취급한다. 계정과 이력은 soft delete 로 DB 에 남지만
   * 조회는 막는다. ACCOUNT_WITHDRAWN(401) 을 쓰면 프론트가 토큰 만료로 오인해 재로그인 흐름을 타므로
   * 반드시 404 로 응답한다.
   */
  private User requireVisibleStudent(Long studentId) {
    User student =
        userRepository
            .findById(studentId)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    if (student.isWithdrawn()) {
      throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    }
    return student;
  }
}
