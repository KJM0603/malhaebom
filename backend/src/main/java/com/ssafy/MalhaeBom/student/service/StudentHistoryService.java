package com.ssafy.MalhaeBom.student.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.TranscriptAiReportRepository;
import com.ssafy.MalhaeBom.report.repository.UserAiReportRepository;
import com.ssafy.MalhaeBom.student.dto.StudentDebateDetailResponse;
import com.ssafy.MalhaeBom.student.dto.StudentEvaluationResponse;
import com.ssafy.MalhaeBom.student.dto.StudentProfileResponse;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
      UserAiReportRepository userAiReportRepository) {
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

    List<StudentDebateDetailResponse.TranscriptResponse> transcripts =
        roles.stream()
            .flatMap(
                role ->
                    debateTranscriptRepository
                        .findAllByDebateRoomRoleIdOrderBySpokenAtAsc(role.getId())
                        .stream())
            .sorted(Comparator.comparing(transcript -> transcript.getSpokenAt()))
            .map(
                transcript ->
                    StudentDebateDetailResponse.TranscriptResponse.from(
                        transcript,
                        transcriptAiReportRepository.findAllByTranscriptIdOrderByCreatedAtAsc(
                            transcript.getId())))
            .toList();
    return StudentDebateDetailResponse.from(
        representativeRole, getEvaluation(studentId, debateRoomId), transcripts);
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
