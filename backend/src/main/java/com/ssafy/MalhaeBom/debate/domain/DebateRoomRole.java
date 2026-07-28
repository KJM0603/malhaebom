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
}
