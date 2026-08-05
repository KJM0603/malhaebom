package com.ssafy.MalhaeBom.debate.domain;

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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "debate_room_role")
public class DebateRoomRole {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "debate_room_role_id")
  private Long id;

  @Column(name = "debate_room_id", nullable = false)
  private Long debateRoomId;

  @Column(name = "user_id")
  private Long userId;

  @Column(name = "debate_role_definition_id", nullable = false)
  private Long debateRoleDefinitionId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_room_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_room_role_room"))
  private DebateRoom debateRoom;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_room_role_user"))
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "debate_role_definition_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_debate_room_role_definition"))
  private DebateRoleDefinition debateRoleDefinition;

  public static DebateRoomRole create(
      Long debateRoomId, Long userId, Long debateRoleDefinitionId) {
    DebateRoomRole role = new DebateRoomRole();
    role.debateRoomId = debateRoomId;
    role.userId = userId;
    role.debateRoleDefinitionId = debateRoleDefinitionId;
    return role;
  }
}
