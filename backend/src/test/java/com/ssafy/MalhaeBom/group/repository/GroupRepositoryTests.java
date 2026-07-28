package com.ssafy.MalhaeBom.group.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.GroupMemberId;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class GroupRepositoryTests {

    private static final Long TEST_TEACHER_ID = 900000001L;
    private static final Long TEST_STUDENT_ID = 900000002L;

    @Autowired
    private LearningGroupRepository learningGroupRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update(
                "INSERT INTO users (user_id, kakao_id, role, email) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT (user_id) DO NOTHING",
                TEST_TEACHER_ID,
                990000001L,
                "ROLE_NO_INFO",
                "jpa-test-teacher@example.com");
        jdbcTemplate.update(
                "INSERT INTO users (user_id, kakao_id, role, email) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT (user_id) DO NOTHING",
                TEST_STUDENT_ID,
                990000002L,
                "ROLE_NO_INFO",
                "jpa-test-student@example.com");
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
        LearningGroup group = learningGroupRepository.saveAndFlush(
                new LearningGroup(inviteCode(), "우리 반", null, TEST_TEACHER_ID));
        GroupMember member = new GroupMember(TEST_STUDENT_ID, group.getGroupId());

        groupMemberRepository.saveAndFlush(member);

        GroupMember found = groupMemberRepository.findById(
                new GroupMemberId(TEST_STUDENT_ID, group.getGroupId())).orElse(null);
        assertThat(found).isNotNull();
        assertThat(found.getUserId()).isEqualTo(TEST_STUDENT_ID);
        assertThat(found.getGroupId()).isEqualTo(group.getGroupId());
    }

    private String inviteCode() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 4).toUpperCase();
    }
}
