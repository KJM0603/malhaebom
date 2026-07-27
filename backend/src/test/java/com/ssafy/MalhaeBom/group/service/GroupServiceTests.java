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
import com.ssafy.MalhaeBom.group.dto.CreateGroupRequest;
import com.ssafy.MalhaeBom.group.dto.GroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupRequest;
import com.ssafy.MalhaeBom.group.exception.InviteCodeCollisionException;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class GroupServiceTests {

    @Mock
    private CurrentUserIdProvider currentUserIdProvider;

    @Mock
    private UserRepository userRepository;

    @Mock
    private InviteCodeGenerator inviteCodeGenerator;

    @Mock
    private LearningGroupCreator learningGroupCreator;

    @Mock
    private LearningGroupRepository learningGroupRepository;

    @Mock
    private GroupMemberRepository groupMemberRepository;

    private GroupService groupService;

    @BeforeEach
    void setUp() {
        groupService = new GroupService(
                currentUserIdProvider,
                userRepository,
                inviteCodeGenerator,
                learningGroupCreator,
                learningGroupRepository,
                groupMemberRepository);
    }

    @Test
    void teacherCanCreateGroupWithFourCharacterInviteCode() {
        LearningGroup savedGroup = group("AB12", 1L, 10L);
        givenCurrentUser(10L, UserRole.ROLE_TEACHER);
        when(inviteCodeGenerator.generate()).thenReturn("AB12");
        when(learningGroupCreator.create(10L, "우리 반", "설명", "AB12"))
                .thenReturn(savedGroup);

        GroupResponse response = groupService.create(new CreateGroupRequest("우리 반", "설명"));

        assertThat(response.inviteCode()).matches("[A-Z0-9]{4}");
        assertThat(response.memberCount()).isZero();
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
        when(learningGroupCreator.create(10L, "우리 반", null, "CD34"))
                .thenReturn(savedGroup);

        GroupResponse response = groupService.create(new CreateGroupRequest("우리 반", null));

        assertThat(response.inviteCode()).isEqualTo("CD34");
        verify(inviteCodeGenerator, org.mockito.Mockito.times(2)).generate();
    }

    @Test
    void studentCanJoinWithTrimmedLowercaseCode() {
        LearningGroup learningGroup = group("AB12", 1L, 10L);
        givenCurrentUser(20L, UserRole.ROLE_STUDENT);
        when(learningGroupRepository.findByInviteCode("AB12"))
                .thenReturn(Optional.of(learningGroup));
        when(groupMemberRepository.existsById(new GroupMemberId(20L, 1L))).thenReturn(false);

        GroupResponse response = groupService.join(new JoinGroupRequest(" ab12 "));

        assertThat(response.inviteCode()).isEqualTo("AB12");
        assertThat(response.memberCount()).isEqualTo(1);
        verify(groupMemberRepository).save(any(GroupMember.class));
    }

    @Test
    void duplicateJoinDoesNotIncreaseMemberCount() {
        LearningGroup learningGroup = group("AB12", 1L, 10L);
        givenCurrentUser(20L, UserRole.ROLE_STUDENT);
        when(learningGroupRepository.findByInviteCode("AB12"))
                .thenReturn(Optional.of(learningGroup));
        when(groupMemberRepository.existsById(new GroupMemberId(20L, 1L))).thenReturn(true);

        GroupResponse response = groupService.join(new JoinGroupRequest("AB12"));

        assertThat(response.memberCount()).isZero();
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
        when(learningGroupRepository.findByInviteCode("AB12"))
                .thenReturn(Optional.empty());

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
}
