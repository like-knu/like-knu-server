package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/** 어드민에서 정한 챗봇 공개 비율. 고치지 않고 새로 쌓으며, 마지막 값을 쓴다. */
@Getter
@Table(name = "chat_open_percent")
@Entity
public class ChatOpenPercent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "percent", nullable = false)
    private int percent;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ChatOpenPercent() {
    }

    public ChatOpenPercent(int percent, LocalDateTime now) {
        this.percent = percent;
        this.createdAt = now;
    }
}
