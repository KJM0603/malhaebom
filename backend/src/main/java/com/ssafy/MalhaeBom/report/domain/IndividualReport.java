package com.ssafy.MalhaeBom.report.domain;

import com.ssafy.MalhaeBom.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "individual_report")
public class IndividualReport {

  @Id
  @Column(name = "report_id")
  private Long reportId;

  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Column(name = "priority_improvement", columnDefinition = "TEXT")
  private String priorityImprovement;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "growth_observation_json", columnDefinition = "JSON")
  private String growthObservationJson;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "report_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_individual_report_report"))
  private AiReport report;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_individual_report_user"))
  private User user;

  public static IndividualReport create(
      Long reportId,
      Long userId,
      String priorityImprovement,
      String growthObservationJson) {
    IndividualReport report = new IndividualReport();
    report.reportId = reportId;
    report.userId = userId;
    report.priorityImprovement = priorityImprovement;
    report.growthObservationJson = growthObservationJson;
    return report;
  }
}
