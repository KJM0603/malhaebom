package com.ssafy.MalhaeBom.group.service;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.group.exception.InviteCodeCollisionException;
import com.ssafy.MalhaeBom.group.repository.LearningGroupRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LearningGroupCreator {

    private final LearningGroupRepository learningGroupRepository;

    public LearningGroupCreator(LearningGroupRepository learningGroupRepository) {
        this.learningGroupRepository = learningGroupRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public LearningGroup create(
            Long ownerUserId,
            String groupName,
            String groupDescription,
            String inviteCode) {
        if (learningGroupRepository.existsByInviteCode(inviteCode)) {
            throw new InviteCodeCollisionException();
        }

        try {
            LearningGroup group = new LearningGroup(inviteCode, groupName, groupDescription, ownerUserId);
            return learningGroupRepository.saveAndFlush(group);
        } catch (DataIntegrityViolationException exception) {
            if (isInviteCodeConstraintViolation(exception)) {
                throw new InviteCodeCollisionException();
            }
            throw exception;
        }
    }

    private boolean isInviteCodeConstraintViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause.getMessage() != null
                    && cause.getMessage().contains("uq_learning_group_invite_code")) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
