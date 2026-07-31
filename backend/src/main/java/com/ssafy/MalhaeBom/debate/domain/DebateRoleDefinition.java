package com.ssafy.MalhaeBom.debate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "debate_role_definition")
public class DebateRoleDefinition {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "debate_role_definition_id")
  private Long id;

  @Column(name = "debate_type", nullable = false, length = 30)
  private String debateType;

  @Column(name = "team_side", nullable = false, length = 10)
  private String teamSide;

  @Column(name = "role_name", nullable = false, length = 50)
  private String roleName;

  @Column(name = "stage_order", nullable = false)
  private int stageOrder;

  @Column(name = "speech_seconds", nullable = false)
  private Integer speechSeconds;

  /**
   * 토론 시작 시점의 역할·제한시간을 보존하는 방별 스냅샷이다.
   * 서로 다른 토론방이 같은 표시값을 사용해도 레코드를 공유하지 않는다.
   */
  public static DebateRoleDefinition create(
      String debateType, String teamSide, String roleName, int stageOrder, int speechSeconds) {
    DebateRoleDefinition definition = new DebateRoleDefinition();
    definition.debateType = debateType;
    definition.teamSide = teamSide;
    definition.roleName = roleName;
    definition.stageOrder = stageOrder;
    definition.speechSeconds = speechSeconds;
    return definition;
  }
}
