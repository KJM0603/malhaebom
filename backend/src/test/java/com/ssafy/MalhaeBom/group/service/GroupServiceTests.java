package com.ssafy.MalhaeBom.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.dto.CreateGroupRequest;
import com.ssafy.MalhaeBom.group.dto.CreateGroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupRequest;
import com.ssafy.MalhaeBom.group.dto.JoinGroupResponse;
import com.ssafy.MalhaeBom.group.dto.GroupStudentResponse;
import com.ssafy.MalhaeBom.group.dto.GroupSummaryResponse;
import com.ssafy.MalhaeBom.group.exception.InviteCodeCollisionException;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import com.ssafy.MalhaeBom.report.repository.IndividualReportRepository;
import com.ssafy.MalhaeBom.report.repository.AiReportCriterionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRoleRepository;
import com.ssafy.MalhaeBom.report.domain.AiReport;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GroupServiceTests {

  @Mock private CurrentUserIdProvider currentUserIdProvider;

  @Mock private UserRepository userRepository;

  @Mock private InviteCodeGenerator inviteCodeGenerator;

  @Mock private LearningGroupCreator learningGroupCreator;

  @Mock private LearningGroupRepository learningGroupRepository;

  @Mock private GroupMemberRepository groupMemberRepository;

  @Mock private IndividualReportRepository individualReportRepository;

  @Mock private AiReportCriterionRepository aiReportCriterionRepository;

  @Mock private DebateRoomRoleRepository debateRoomRoleRepository;

  private GroupService groupService;

  @BeforeEach
  void setUp() {
    groupService =
        new GroupService(
            currentUserIdProvider,
            userRepository,
            inviteCodeGenerator,
            learningGroupCreator,
            learningGroupRepository,
            groupMemberRepository,
            individualReportRepository,
            aiReportCriterionRepository,
            debateRoomRoleRepository);
  }

  @Test
  void teacherCanCreateGroupWithFourCharacterInviteCode() {
    LearningGroup savedGroup = group("AB12", 1L, 10L);
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(inviteCodeGenerator.generate()).thenReturn("AB12");
    when(learningGroupCreator.create(10L, "우리 반", "설명", "AB12")).thenReturn(savedGroup);

    CreateGroupResponse response = groupService.create(new CreateGroupRequest("우리 반", "설명"));

    assertThat(response.inviteCode()).matches("[A-Z0-9]{4}");
    verify(learningGroupCreator).create(10L, "우리 반", "설명", "AB12");
  }

  @Test
  void studentCannotCreateGroup() {
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);

    assertThatThrownBy(() -> groupService.create(new CreateGroupRequest("우리 반", null)))
        .isInstanceOf(BusinessException.class)
        .extracting(exception -> ((BusinessException) exception).errorCode())
        .isEqualTo(ErrorCode.FORBIDDEN);
  }

  @Test
  void retriesWhenInviteCodeCollides() {
    LearningGroup savedGroup = group("CD34", 1L, 10L);
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(inviteCodeGenerator.generate()).thenReturn("AB12", "CD34");
    when(learningGroupCreator.create(10L, "우리 반", null, "AB12"))
        .thenThrow(new InviteCodeCollisionException());
    when(learningGroupCreator.create(10L, "우리 반", null, "CD34")).thenReturn(savedGroup);

    CreateGroupResponse response = groupService.create(new CreateGroupRequest("우리 반", null));

    assertThat(response.inviteCode()).isEqualTo("CD34");
    verify(inviteCodeGenerator, org.mockito.Mockito.times(2)).generate();
  }

  @Test
  void studentCanJoinWithTrimmedLowercaseCode() {
    LearningGroup learningGroup = group("AB12", 1L, 10L);
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);
    when(learningGroupRepository.findByInviteCode("AB12")).thenReturn(Optional.of(learningGroup));
    when(groupMemberRepository.existsById(new GroupMemberId(20L, 1L))).thenReturn(false);

    JoinGroupResponse response = groupService.join(new JoinGroupRequest(" ab12 "));

    verify(groupMemberRepository).save(any(GroupMember.class));
  }

  @Test
  void duplicateJoinDoesNotIncreaseMemberCount() {
    LearningGroup learningGroup = group("AB12", 1L, 10L);
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);
    when(learningGroupRepository.findByInviteCode("AB12")).thenReturn(Optional.of(learningGroup));
    when(groupMemberRepository.existsById(new GroupMemberId(20L, 1L))).thenReturn(true);

    JoinGroupResponse response = groupService.join(new JoinGroupRequest("AB12"));

    verify(groupMemberRepository, never()).save(any(GroupMember.class));
  }

  @Test
  void invalidInviteCodeReturnsDefinedError() {
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);

    assertThatThrownBy(() -> groupService.join(new JoinGroupRequest("12$4")))
        .isInstanceOf(BusinessException.class)
        .extracting(exception -> ((BusinessException) exception).errorCode())
        .isEqualTo(ErrorCode.INVALID_INVITE_CODE);
  }

  @Test
  void missingGroupReturnsGroupNotFound() {
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);
    when(learningGroupRepository.findByInviteCode("AB12")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> groupService.join(new JoinGroupRequest("AB12")))
        .isInstanceOf(BusinessException.class)
        .extracting(exception -> ((BusinessException) exception).errorCode())
        .isEqualTo(ErrorCode.GROUP_NOT_FOUND);
  }

  @Test
  void teacherCannotJoinGroup() {
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);

    assertThatThrownBy(() -> groupService.join(new JoinGroupRequest("AB12")))
        .isInstanceOf(BusinessException.class)
        .extracting(exception -> ((BusinessException) exception).errorCode())
        .isEqualTo(ErrorCode.FORBIDDEN);
  }

  @Test
  void withdrawnUserCannotUseGroupService() {
    User withdrawnUser = user(20L, UserRole.ROLE_STUDENT);
    withdrawnUser.withdraw(java.time.LocalDateTime.of(2026, 7, 28, 15, 30));
    when(currentUserIdProvider.currentUserId()).thenReturn(20L);
    when(userRepository.findById(20L)).thenReturn(Optional.of(withdrawnUser));

    assertThatThrownBy(() -> groupService.join(new JoinGroupRequest("AB12")))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.ACCOUNT_WITHDRAWN));
  }

  @Test
  void teacherCanListOnlyManagedGroups() {
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(learningGroupRepository.findAllByOwnerUserIdOrderByGroupIdDesc(10L))
        .thenReturn(List.of(group("AB12", 1L, 10L)));

    List<GroupSummaryResponse> response = groupService.getManagedGroups();

    assertThat(response).hasSize(1);
    assertThat(response.get(0).inviteCode()).isEqualTo("AB12");
  }

  @Test
  void studentCanListParticipatingGroupsWithoutInviteCode() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    LearningGroup group = group("AB12", 1L, 10L);
    GroupMember member = new GroupMember(20L, 1L);
    ReflectionTestUtils.setField(member, "user", student);
    ReflectionTestUtils.setField(member, "group", group);
    givenCurrentUser(20L, UserRole.ROLE_STUDENT);
    when(groupMemberRepository.findAllByUserIdOrderByGroupIdDesc(20L))
        .thenReturn(List.of(member));

    List<GroupSummaryResponse> response = groupService.getParticipatingGroups();

    assertThat(response).hasSize(1);
    assertThat(response.get(0).inviteCode()).isNull();
  }

  @Test
  void teacherCanFilterStudentsInManagedGroupByName() {
    User matchingStudent = user(20L, UserRole.ROLE_STUDENT);
    matchingStudent.completeOnboarding("김학생", 2, UserRole.ROLE_STUDENT);
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group("AB12", 1L, 10L)));
    PageRequest pageable =
        PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "user.realName"));
    when(groupMemberRepository
            .findByGroupIdAndUserWithdrawnAtIsNullAndUserRealNameContainingIgnoreCase(
                1L, "김", pageable))
        .thenReturn(new PageImpl<>(List.of(member(matchingStudent, 1L)), pageable, 1));
    when(debateRoomRoleRepository.countParticipatedDebates(20L, 1L)).thenReturn(7L);

    com.ssafy.MalhaeBom.common.response.PageResponse<GroupStudentResponse> response =
        groupService.getStudents(1L, "김", 0, 10);

    assertThat(response.content())
        .extracting(GroupStudentResponse::realName)
        .containsExactly("김학생");
    assertThat(response.totalElements()).isEqualTo(1);
    assertThat(response.content().get(0).participationCount()).isEqualTo(7);
    verify(individualReportRepository)
        .findFirstByUserIdAndReportDebateRoomGroupIdOrderByReportCreatedAtDesc(
            20L, 1L);
  }

  @Test
  void teacherCannotReadStudentInAnotherTeachersGroup() {
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group("AB12", 1L, 99L)));

    assertThatThrownBy(() -> groupService.getStudent(1L, 20L))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verify(groupMemberRepository, never()).findById(any());
  }

  @Test
  void rejectsInvalidStudentPageSize() {
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group("AB12", 1L, 10L)));

    assertThatThrownBy(() -> groupService.getStudents(1L, "", 0, 101))
        .isInstanceOfSatisfying(
            BusinessException.class,
            exception -> assertThat(exception.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
  }

  @Test
  void returnsLatestReportCriterionScoresForStudent() {
    User student = user(20L, UserRole.ROLE_STUDENT);
    GroupMember member = member(student, 1L);
    IndividualReport individualReport = org.mockito.Mockito.mock(IndividualReport.class);
    AiReport aiReport = org.mockito.Mockito.mock(AiReport.class);
    AiReportCriterion criterion = org.mockito.Mockito.mock(AiReportCriterion.class);
    givenCurrentUser(10L, UserRole.ROLE_TEACHER);
    when(learningGroupRepository.findById(1L)).thenReturn(Optional.of(group("AB12", 1L, 10L)));
    when(groupMemberRepository.findById(new GroupMemberId(20L, 1L))).thenReturn(Optional.of(member));
    when(individualReportRepository
            .findFirstByUserIdAndReportDebateRoomGroupIdOrderByReportCreatedAtDesc(
                20L, 1L))
        .thenReturn(Optional.of(individualReport));
    when(individualReport.getReportId()).thenReturn(100L);
    when(individualReport.getPriorityImprovement()).thenReturn("근거를 더 구체화하세요.");
    when(individualReport.getReport()).thenReturn(aiReport);
    when(aiReport.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 7, 29, 14, 0));
    when(aiReportCriterionRepository.findAllByReportIdOrderByCriterionCodeAsc(100L))
        .thenReturn(List.of(criterion));
    when(criterion.getCriterionCode()).thenReturn("P1");
    when(criterion.getSpeechScore()).thenReturn("잘함");

    GroupStudentResponse response = groupService.getStudent(1L, 20L);

    assertThat(response.recentEvaluation().criterionScores()).hasSize(1);
    assertThat(response.recentEvaluation().criterionScores().get(0).criterionCode()).isEqualTo("P1");
    assertThat(response.recentEvaluation().criterionScores().get(0).score()).isEqualTo(3);
  }

  private void givenCurrentUser(Long userId, UserRole role) {
    when(currentUserIdProvider.currentUserId()).thenReturn(userId);
    when(userRepository.findById(userId)).thenReturn(Optional.of(user(userId, role)));
  }

  private User user(Long userId, UserRole role) {
    User user = new User(userId, userId + 1_000_000L, "test-" + userId + "@example.com");
    user.completeOnboarding("테스트 사용자", 1, role);
    return user;
  }

  private LearningGroup group(String inviteCode, Long groupId, Long ownerUserId) {
    LearningGroup learningGroup = new LearningGroup(inviteCode, "우리 반", null, ownerUserId);
    ReflectionTestUtils.setField(learningGroup, "groupId", groupId);
    return learningGroup;
  }

  private GroupMember member(User user, Long groupId) {
    GroupMember member = new GroupMember(user.getId(), groupId);
    ReflectionTestUtils.setField(member, "user", user);
    return member;
  }
}
