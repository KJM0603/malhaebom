package com.ssafy.MalhaeBom.group.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import com.ssafy.MalhaeBom.user.domain.User;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(
    name = "learning_group",
    uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uq_learning_group_invite_code", columnNames = "invite_code"))
public class LearningGroup {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "group_id")
  private Long groupId;

  @Column(name = "invite_code", nullable = false, length = 20)
  private String inviteCode;

  @Column(name = "group_name", nullable = false, length = 100)
  private String groupName;

  @Column(name = "group_description", length = 500)
  private String groupDescription;

  @Column(name = "member_count", nullable = false)
  @ColumnDefault("0")
  private int memberCount;

  @Column(name = "owner_user_id", nullable = false)
  private Long ownerUserId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "owner_user_id",
      insertable = false,
      updatable = false,
      foreignKey = @ForeignKey(name = "fk_learning_group_owner"))
  private User owner;

  public LearningGroup(
      String inviteCode, String groupName, String groupDescription, Long ownerUserId) {
    this.inviteCode = inviteCode;
    this.groupName = groupName;
    this.groupDescription = groupDescription;
    this.memberCount = 0;
    this.ownerUserId = ownerUserId;
  }

  public void increaseMemberCount() {
    memberCount++;
  }
}
