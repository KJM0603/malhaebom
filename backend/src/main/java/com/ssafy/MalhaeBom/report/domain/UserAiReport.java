package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "user_ai_report")
public class UserAiReport {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "user_report_id")
  private Long id;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String content;

  @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
  @ColumnDefault("CURRENT_TIMESTAMP")
  private LocalDateTime createdAt;

  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Column(name = "session_count")
  private Integer sessionCount;

  @Column(name = "window_from", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime windowFrom;

  @Column(name = "window_to", columnDefinition = "TIMESTAMP(0)")
  private LocalDateTime windowTo;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "source_individual_report_ids", columnDefinition = "JSON")
  private String sourceIndividualReportIds;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "result_json", columnDefinition = "JSON")
  private String resultJson;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "audit_json", columnDefinition = "JSON")
  private String auditJson;

  @Column(name = "input_fingerprint", length = 64)
  private String inputFingerprint;

  @Column(name = "growth_policy_version", length = 20)
  private String growthPolicyVersion;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_user_ai_report_user"))
  private User user;

  public static UserAiReport create(
      Long userId,
      String content,
      Integer sessionCount,
      LocalDateTime windowFrom,
      LocalDateTime windowTo,
      String sourceIndividualReportIds,
      String resultJson,
      String auditJson,
      String inputFingerprint,
      String growthPolicyVersion) {
    UserAiReport report = new UserAiReport();
    report.userId = userId;
    report.content = content;
    report.createdAt = LocalDateTime.now();
    report.sessionCount = sessionCount;
    report.windowFrom = windowFrom;
    report.windowTo = windowTo;
    report.sourceIndividualReportIds = sourceIndividualReportIds;
    report.resultJson = resultJson;
    report.auditJson = auditJson;
    report.inputFingerprint = inputFingerprint;
    report.growthPolicyVersion = growthPolicyVersion;
    return report;
  }
}
