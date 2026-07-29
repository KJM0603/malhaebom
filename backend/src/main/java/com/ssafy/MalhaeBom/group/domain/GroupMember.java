package com.ssafy.MalhaeBom.group.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import com.ssafy.MalhaeBom.user.domain.User;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "group_member")
@IdClass(GroupMemberId.class)
public class GroupMember {

  @Id
  @Column(name = "user_id")
  private Long userId;

  @Id
  @Column(name = "group_id")
  private Long groupId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_group_member_user"))
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "group_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_group_member_group"))
  private LearningGroup group;

  public GroupMember(Long userId, Long groupId) {
    this.userId = userId;
    this.groupId = groupId;
  }
}
