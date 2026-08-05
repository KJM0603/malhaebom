package com.ssafy.MalhaeBom.group.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.common.response.PageResponse;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.dto.CreateGroupRequest;
import com.ssafy.MalhaeBom.group.dto.CreateGroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupRequest;
import com.ssafy.MalhaeBom.group.dto.JoinGroupResponse;
import com.ssafy.MalhaeBom.group.dto.GroupStudentResponse;
import com.ssafy.MalhaeBom.group.dto.GroupSummaryResponse;
import com.ssafy.MalhaeBom.group.dto.RecentEvaluationResponse;
import com.ssafy.MalhaeBom.group.exception.InviteCodeCollisionException;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupService {

  private static final int MAX_CREATE_ATTEMPTS = 10;
  private static final Pattern INVITE_CODE_PATTERN = Pattern.compile("^[A-Z0-9]{4}$");

  private final CurrentUserIdProvider currentUserIdProvider;
  private final UserRepository userRepository;
  private final InviteCodeGenerator inviteCodeGenerator;
  private final LearningGroupCreator learningGroupCreator;
  private final LearningGroupRepository learningGroupRepository;
  private final GroupMemberRepository groupMemberRepository;
  private final IndividualReportRepository individualReportRepository;
  private final AiReportCriterionRepository aiReportCriterionRepository;
  private final DebateRoomRoleRepository debateRoomRoleRepository;

  public GroupService(
      CurrentUserIdProvider currentUserIdProvider,
      UserRepository userRepository,
      InviteCodeGenerator inviteCodeGenerator,
      LearningGroupCreator learningGroupCreator,
      LearningGroupRepository learningGroupRepository,
      GroupMemberRepository groupMemberRepository,
      IndividualReportRepository individualReportRepository,
      AiReportCriterionRepository aiReportCriterionRepository,
      DebateRoomRoleRepository debateRoomRoleRepository) {
    this.currentUserIdProvider = currentUserIdProvider;
    this.userRepository = userRepository;
    this.inviteCodeGenerator = inviteCodeGenerator;
    this.learningGroupCreator = learningGroupCreator;
    this.learningGroupRepository = learningGroupRepository;
    this.groupMemberRepository = groupMemberRepository;
    this.individualReportRepository = individualReportRepository;
    this.aiReportCriterionRepository = aiReportCriterionRepository;
    this.debateRoomRoleRepository = debateRoomRoleRepository;
  }

  public CreateGroupResponse create(CreateGroupRequest request) {
    User currentUser = getCurrentUser();
    requireRole(currentUser, UserRole.ROLE_TEACHER);

    for (int attempt = 0; attempt < MAX_CREATE_ATTEMPTS; attempt++) {
      try {
        LearningGroup group =
            learningGroupCreator.create(
                currentUser.getId(),
                request.groupName(),
                request.groupDescription(),
                inviteCodeGenerator.generate());
        return CreateGroupResponse.from(group);
      } catch (InviteCodeCollisionException exception) {
        // Generate another code in a new transaction.
      }
    }

    throw new IllegalStateException("초대코드 생성에 실패했습니다.");
  }

  @Transactional
  public JoinGroupResponse join(JoinGroupRequest request) {
    User currentUser = getCurrentUser();
    requireRole(currentUser, UserRole.ROLE_STUDENT);
    String inviteCode = normalizeInviteCode(request.inviteCode());

    LearningGroup group =
        learningGroupRepository
            .findByInviteCode(inviteCode)
            .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));

    GroupMemberId memberId = new GroupMemberId(currentUser.getId(), group.getGroupId());
    if (!groupMemberRepository.existsById(memberId)) {
      groupMemberRepository.save(new GroupMember(currentUser.getId(), group.getGroupId()));
      group.increaseMemberCount();
    }

    return JoinGroupResponse.from(group);
  }

  @Transactional(readOnly = true)
  public List<GroupSummaryResponse> getManagedGroups() {
    User currentUser = getCurrentUser();
    requireRole(currentUser, UserRole.ROLE_TEACHER);
    return learningGroupRepository.findAllByOwnerUserIdOrderByGroupIdDesc(currentUser.getId()).stream()
        .map(group -> GroupSummaryResponse.from(group, true))
        .toList();
  }

  @Transactional(readOnly = true)
  public List<GroupSummaryResponse> getParticipatingGroups() {
    User currentUser = getCurrentUser();
    requireRole(currentUser, UserRole.ROLE_STUDENT);
    return groupMemberRepository.findAllByUserIdOrderByGroupIdDesc(currentUser.getId()).stream()
        .map(member -> GroupSummaryResponse.from(member.getGroup(), false))
        .toList();
  }

  @Transactional(readOnly = true)
  public PageResponse<GroupStudentResponse> getStudents(
      Long groupId, String keyword, int page, int size) {
    requireManagedGroup(groupId);
    if (page < 0 || size < 1 || size > 100) {
      throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }
    String normalizedKeyword = keyword == null ? "" : keyword.trim();
    PageRequest pageable =
        PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "user.realName"));
    Page<GroupStudentResponse> students =
        groupMemberRepository
            .findByGroupIdAndUserWithdrawnAtIsNullAndUserRealNameContainingIgnoreCase(
                groupId, normalizedKeyword, pageable)
            .map(member -> toStudentResponse(groupId, member.getUser()));
    return PageResponse.from(students);
  }

  @Transactional(readOnly = true)
  public GroupStudentResponse getStudent(Long groupId, Long studentId) {
    requireManagedGroup(groupId);
    GroupMember member =
        groupMemberRepository
            .findById(new GroupMemberId(studentId, groupId))
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    if (member.getUser().isWithdrawn()) {
      throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
    }
    return toStudentResponse(groupId, member.getUser());
  }

  private void requireManagedGroup(Long groupId) {
    User currentUser = getCurrentUser();
    requireRole(currentUser, UserRole.ROLE_TEACHER);
    LearningGroup group =
        learningGroupRepository
            .findById(groupId)
            .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));
    if (!group.getOwnerUserId().equals(currentUser.getId())) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }

  private GroupStudentResponse toStudentResponse(Long groupId, User user) {
    RecentEvaluationResponse recentEvaluation =
        individualReportRepository
            .findFirstByUserIdAndReportDebateRoomGroupIdOrderByReportCreatedAtDesc(
                user.getId(), groupId)
            .map(
                report ->
                    RecentEvaluationResponse.from(
                        report,
                        aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(
                            report.getReportId())))
            .orElse(null);
    long participationCount =
        debateRoomRoleRepository.countParticipatedDebates(user.getId(), groupId);
    return GroupStudentResponse.from(user, participationCount, recentEvaluation);
  }

  private User getCurrentUser() {
    Long currentUserId = currentUserIdProvider.currentUserId();
    User currentUser =
        userRepository
        .findById(currentUserId)
        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    if (currentUser.isWithdrawn()) {
      throw new BusinessException(ErrorCode.ACCOUNT_WITHDRAWN);
    }
    return currentUser;
  }

  private String normalizeInviteCode(String inviteCode) {
    String normalized = inviteCode.trim().toUpperCase(Locale.ROOT);
    if (!INVITE_CODE_PATTERN.matcher(normalized).matches()) {
      throw new BusinessException(ErrorCode.INVALID_INVITE_CODE);
    }
    return normalized;
  }

  private void requireRole(User currentUser, UserRole requiredRole) {
    if (currentUser.getRole() != requiredRole) {
      throw new BusinessException(ErrorCode.FORBIDDEN);
    }
  }
}
