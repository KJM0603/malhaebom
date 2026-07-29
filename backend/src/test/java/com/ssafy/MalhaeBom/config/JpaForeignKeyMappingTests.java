package com.ssafy.MalhaeBom.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.ssafy.MalhaeBom.debate.domain.DebateRoom;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomRole;
import com.ssafy.MalhaeBom.debate.domain.DebateTranscript;
import com.ssafy.MalhaeBom.group.domain.GroupMember;
import com.ssafy.MalhaeBom.group.domain.LearningGroup;
import com.ssafy.MalhaeBom.notification.domain.Notification;
import com.ssafy.MalhaeBom.report.domain.AiReport;
import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;
import com.ssafy.MalhaeBom.report.domain.TranscriptAiReport;
import com.ssafy.MalhaeBom.report.domain.UserAiReport;
import com.ssafy.MalhaeBom.report.domain.IndividualReport;
import com.ssafy.MalhaeBom.report.domain.TeamReport;
import com.ssafy.MalhaeBom.report.domain.FinalReport;
import com.ssafy.MalhaeBom.support.domain.HelpRequestLog;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.Test;

class JpaForeignKeyMappingTests {

  @Test
  void mapsAllErdForeignKeysAsReadOnlyAssociations() throws NoSuchFieldException {
    List<ExpectedForeignKey> expected =
        List.of(
            fk(LearningGroup.class, "owner", "owner_user_id", "fk_learning_group_owner"),
            fk(GroupMember.class, "user", "user_id", "fk_group_member_user"),
            fk(GroupMember.class, "group", "group_id", "fk_group_member_group"),
            fk(DebateRoom.class, "host", "host_user_id", "fk_debate_room_host"),
            fk(DebateRoom.class, "group", "group_id", "fk_debate_room_group"),
            fk(DebateRoomRole.class, "debateRoom", "debate_room_id", "fk_debate_room_role_room"),
            fk(DebateRoomRole.class, "user", "user_id", "fk_debate_room_role_user"),
            fk(
                DebateRoomRole.class,
                "debateRoleDefinition",
                "debate_role_definition_id",
                "fk_debate_room_role_definition"),
            fk(
                DebateTranscript.class,
                "debateRoomRole",
                "debate_room_role_id",
                "fk_debate_transcript_role"),
            fk(AiReport.class, "debateRoom", "debate_room_id", "fk_ai_report_room"),
            fk(TeamReport.class, "report", "report_id", "fk_team_report_report"),
            fk(AiReportCriterion.class, "report", "report_id", "fk_ai_report_criterion_report"),
            fk(
                IndividualReport.class,
                "report",
                "report_id",
                "fk_individual_report_report"),
            fk(
                IndividualReport.class,
                "debateRoomRole",
                "debate_room_role_id",
                "fk_individual_report_role"),
            fk(FinalReport.class, "debateRoom", "debate_room_id", "fk_final_report_room"),
            fk(
                TranscriptAiReport.class,
                "transcript",
                "transcript_id",
                "fk_transcript_ai_report_transcript"),
            fk(
                TranscriptAiReport.class,
                "reportCriterion",
                "report_criterion_id",
                "fk_transcript_ai_report_criterion"),
            fk(UserAiReport.class, "user", "user_id", "fk_user_ai_report_user"),
            fk(HelpRequestLog.class, "debateRoom", "debate_room_id", "fk_help_request_log_room"),
            fk(
                HelpRequestLog.class,
                "requester",
                "requester_user_id",
                "fk_help_request_log_requester"),
            fk(
                HelpRequestLog.class,
                "handler",
                "handled_by_user_id",
                "fk_help_request_log_handler"),
            fk(Notification.class, "recipient", "recipient_user_id", "fk_notifications_recipient"));

    assertEquals(22, expected.size());
    for (ExpectedForeignKey relation : expected) {
      Field field = relation.entityType().getDeclaredField(relation.fieldName());
      assertNotNull(
          field.getAnnotation(ManyToOne.class) != null
              ? field.getAnnotation(ManyToOne.class)
              : field.getAnnotation(jakarta.persistence.OneToOne.class),
          relation.toString());

      JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);
      assertNotNull(joinColumn, relation.toString());
      assertEquals(relation.columnName(), joinColumn.name(), relation.toString());
      assertEquals(relation.constraintName(), joinColumn.foreignKey().name(), relation.toString());
      assertFalse(joinColumn.insertable(), relation.toString());
      assertFalse(joinColumn.updatable(), relation.toString());
    }
  }

  private static ExpectedForeignKey fk(
      Class<?> entityType, String fieldName, String columnName, String constraintName) {
    return new ExpectedForeignKey(entityType, fieldName, columnName, constraintName);
  }

  private record ExpectedForeignKey(
      Class<?> entityType, String fieldName, String columnName, String constraintName) {}
}
