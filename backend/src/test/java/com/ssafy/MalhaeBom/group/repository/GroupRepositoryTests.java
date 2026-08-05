package com.ssafy.MalhaeBom.group.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.config.TestRedisRepositoryConfig;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.user.domain.User;
import com.ssafy.MalhaeBom.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(TestRedisRepositoryConfig.class)
class GroupRepositoryTests {

  private static final Long TEST_TEACHER_ID = 900000001L;
  private static final Long TEST_STUDENT_ID = 900000002L;

  @Autowired private LearningGroupRepository learningGroupRepository;

  @Autowired private GroupMemberRepository groupMemberRepository;

  @Autowired private UserRepository userRepository;

  @BeforeEach
  void setUp() {
    userRepository.saveAllAndFlush(
        List.of(
            new User(
                TEST_TEACHER_ID, 990000001L, "jpa-test-teacher@example.com"),
            new User(
                TEST_STUDENT_ID, 990000002L, "jpa-test-student@example.com")));
  }

  @Test
  void savesLearningGroupWithIdentityId() {
    LearningGroup group = new LearningGroup(inviteCode(), "우리 반", null, TEST_TEACHER_ID);

    LearningGroup saved = learningGroupRepository.saveAndFlush(group);

    assertThat(saved.getGroupId()).isPositive();
    assertThat(saved.getMemberCount()).isZero();
  }

  @Test
  void savesAndFindsGroupMemberWithCompositeKey() {
    LearningGroup group =
        learningGroupRepository.saveAndFlush(
            new LearningGroup(inviteCode(), "우리 반", null, TEST_TEACHER_ID));
    GroupMember member = new GroupMember(TEST_STUDENT_ID, group.getGroupId());

    groupMemberRepository.saveAndFlush(member);

    GroupMember found =
        groupMemberRepository
            .findById(new GroupMemberId(TEST_STUDENT_ID, group.getGroupId()))
            .orElse(null);
    assertThat(found).isNotNull();
    assertThat(found.getUserId()).isEqualTo(TEST_STUDENT_ID);
    assertThat(found.getGroupId()).isEqualTo(group.getGroupId());
  }

  private String inviteCode() {
    return UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
  }
}
