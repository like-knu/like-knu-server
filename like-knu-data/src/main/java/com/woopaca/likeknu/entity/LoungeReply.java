package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Table(name = "lounge_reply")
@Entity
public class LoungeReply {

    public static final int AUTO_HIDE_REPORT_THRESHOLD = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "post_id", nullable = false)
    private Long postId;

    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "campus", nullable = false)
    private Campus campus;

    @Column(name = "nickname", nullable = false, length = 40)
    private String nickname;

    @Column(name = "author_token", nullable = false, length = 32)
    private String authorToken;

    @Column(name = "content", nullable = false, length = 80)
    private String content;

    @Column(name = "report_count", nullable = false)
    private int reportCount;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungeReply() {
    }

    @Builder
    public LoungeReply(Long postId, String deviceId, Campus campus, String nickname,
                       String authorToken, String content, LocalDateTime createdAt) {
        this.postId = postId;
        this.deviceId = deviceId;
        this.campus = campus;
        this.nickname = nickname;
        this.authorToken = authorToken;
        this.content = content;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    public boolean registerReport() {
        reportCount++;
        if (reportCount >= AUTO_HIDE_REPORT_THRESHOLD) {
            hidden = true;
            return true;
        }
        return false;
    }

    public void markDeleted() {
        this.deleted = true;
    }

    public void hide() {
        this.hidden = true;
    }

    /** 신고 횟수를 되돌리지 않으면 다음 신고 한 번에 다시 숨겨진다. */
    public void restore() {
        this.hidden = false;
        this.reportCount = 0;
    }
}
