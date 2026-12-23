package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Table(
        name = "lounge_block",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_block_device_author",
                columnNames = {"device_id", "author_token"}
        )
)
@Entity
public class LoungeBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    @Column(name = "author_token", nullable = false, length = 32)
    private String authorToken;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungeBlock() {
    }

    public LoungeBlock(String deviceId, String authorToken) {
        this.deviceId = deviceId;
        this.authorToken = authorToken;
        this.createdAt = LocalDateTime.now();
    }
}
