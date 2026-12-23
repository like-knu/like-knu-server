package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.LoungeReactionType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Table(
        name = "lounge_reaction",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_reaction_post_device",
                columnNames = {"post_id", "device_id"}
        )
)
@Entity
public class LoungeReaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reaction_type", nullable = false)
    private LoungeReactionType reactionType;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungeReaction() {
    }

    @Builder
    public LoungeReaction(Long postId, String deviceId, LoungeReactionType reactionType, LocalDateTime createdAt) {
        this.postId = postId;
        this.deviceId = deviceId;
        this.reactionType = reactionType;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    public void changeType(LoungeReactionType reactionType) {
        this.reactionType = reactionType;
    }
}
