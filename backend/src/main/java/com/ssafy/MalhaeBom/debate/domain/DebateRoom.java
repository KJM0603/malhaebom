package com.ssafy.MalhaeBom.debate.domain;

import com.ssafy.MalhaeBom.group.domain.LearningGroup;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Table(name = "debate_room")
public class DebateRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "debate_room_id")
    private Long id;

    @Column(name = "room_name", nullable = false, length = 100)
    private String roomName;

    @Column(name = "debate_topic", nullable = false, length = 500)
    private String debateTopic;

    @Column(name = "debate_type", nullable = false, length = 30)
    private String debateType;

    @Column(name = "created_at", nullable = false, columnDefinition = "TIMESTAMP(0)")
    @ColumnDefault("CURRENT_TIMESTAMP")
    private LocalDateTime createdAt;

    @Column(name = "ended_at", columnDefinition = "TIMESTAMP(0)")
    private LocalDateTime endedAt;

    @Column(name = "deleted_at", columnDefinition = "TIMESTAMP(0)")
    private LocalDateTime deletedAt;

    @Column(name = "host_user_id", nullable = false)
    private Long hostUserId;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "host_user_id",
        insertable = false,
        updatable = false,
        foreignKey = @ForeignKey(name = "fk_debate_room_host"))
    private User host;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "group_id",
        insertable = false,
        updatable = false,
        foreignKey = @ForeignKey(name = "fk_debate_room_group"))
    private LearningGroup group;

    public static DebateRoom create(
        String roomName, String debateTopic, String debateType, Long hostUserId, Long groupId) {

        return DebateRoom.builder()
            .roomName(roomName)
            .debateTopic(debateTopic)
            .debateType(debateType)
            .hostUserId(hostUserId)
            .groupId(groupId)
            .createdAt(LocalDateTime.now())
            .build();
    }

    public void softDelete() {
        this.deletedAt = LocalDateTime.now();
    }

    public void finish(LocalDateTime endedAt) {
        this.endedAt = endedAt;
    }
}
