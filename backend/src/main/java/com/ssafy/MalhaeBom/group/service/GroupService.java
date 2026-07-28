package com.ssafy.MalhaeBom.group.service;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import com.ssafy.MalhaeBom.group.dto.CreateGroupRequest;
import com.ssafy.MalhaeBom.group.dto.CreateGroupResponse;
import com.ssafy.MalhaeBom.group.dto.JoinGroupRequest;
import com.ssafy.MalhaeBom.group.dto.JoinGroupResponse;
import com.ssafy.MalhaeBom.group.exception.InviteCodeCollisionException;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.repository.GroupMemberRepository;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.domain.UserRole;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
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

    public GroupService(
            CurrentUserIdProvider currentUserIdProvider,
            UserRepository userRepository,
            InviteCodeGenerator inviteCodeGenerator,
            LearningGroupCreator learningGroupCreator,
            LearningGroupRepository learningGroupRepository,
            GroupMemberRepository groupMemberRepository) {
        this.currentUserIdProvider = currentUserIdProvider;
        this.userRepository = userRepository;
        this.inviteCodeGenerator = inviteCodeGenerator;
        this.learningGroupCreator = learningGroupCreator;
        this.learningGroupRepository = learningGroupRepository;
        this.groupMemberRepository = groupMemberRepository;
    }

    public CreateGroupResponse create(CreateGroupRequest request) {
        User currentUser = getCurrentUser();
        requireRole(currentUser, UserRole.ROLE_TEACHER);

        for (int attempt = 0; attempt < MAX_CREATE_ATTEMPTS; attempt++) {
            try {
                LearningGroup group = learningGroupCreator.create(
                        currentUser.getId(),
                        request.groupName(),
                        "",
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
        String inviteCode = normalizeInviteCode(request.groupCode());

        LearningGroup group = learningGroupRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));

        GroupMemberId memberId = new GroupMemberId(currentUser.getId(), group.getGroupId());
        if (!groupMemberRepository.existsById(memberId)) {
            groupMemberRepository.save(new GroupMember(currentUser.getId(), group.getGroupId()));
            group.increaseMemberCount();
        }

        return JoinGroupResponse.from(group);
    }

    private User getCurrentUser() {
        Long currentUserId = currentUserIdProvider.currentUserId();
        return userRepository.findById(currentUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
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
