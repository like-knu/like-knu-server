package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Table(name = "chat_conversation")
@Entity
public class ChatConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 앱에 알려 주는 ID. 순서대로 늘어나는 id는 다른 대화를 짐작할 수 있어 쓰지 않는다. */
    @Column(name = "public_id", nullable = false, unique = true, length = 36)
    private String publicId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_used_at", nullable = false)
    private LocalDateTime lastUsedAt;

    /** 학생이 지운 대화. 앱에는 보여 주지 않고 보관 기간이 지나면 삭제한다. */
    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    protected ChatConversation() {
    }

    public ChatConversation(Device device, LocalDateTime now) {
        this.publicId = UUID.randomUUID().toString();
        this.device = device;
        this.createdAt = now;
        this.lastUsedAt = now;
    }

    public void use(LocalDateTime now) {
        this.lastUsedAt = now;
    }

    public void markDeleted() {
        this.deleted = true;
    }
}
