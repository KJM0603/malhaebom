package com.ssafy.MalhaeBom.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "team_report")
public class TeamReport {

  @Id
  @Column(name = "report_id")
  private Long reportId;

  @Column(name = "team_name", length = 20)
  private String teamName;

  @Column(length = 10)
  private String side;

  @Column(name = "strategy_summary", columnDefinition = "TEXT")
  private String strategySummary;

  @Column(name = "priority_improvement", columnDefinition = "TEXT")
  private String priorityImprovement;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "report_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_team_report_report"))
  private AiReport report;

  public static TeamReport create(
      Long reportId,
      String teamName,
      String side,
      String strategySummary,
      String priorityImprovement) {
    TeamReport report = new TeamReport();
    report.reportId = reportId;
    report.teamName = teamName;
    report.side = side;
    report.strategySummary = strategySummary;
    report.priorityImprovement = priorityImprovement;
    return report;
  }
}
