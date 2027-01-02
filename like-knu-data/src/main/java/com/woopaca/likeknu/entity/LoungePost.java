package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeReactionType;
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
@Table(name = "lounge_post")
@Entity
public class LoungePost {

    public static final int AUTO_HIDE_REPORT_THRESHOLD = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 64)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "campus", nullable = false)
    private Campus campus;

    @Column(name = "nickname", nullable = false, length = 40)
    private String nickname;

    @Column(name = "author_token", nullable = false, length = 32)
    private String authorToken;

    /** 답한 '오늘의 질문'. 질문에 답한 글이 아니면 null */
    @Column(name = "question", length = 60)
    private String question;

    /** 글을 쓸 때 질문의 투표에서 고른 선택지. 나중에 투표를 바꿔도 그대로 둔다. 투표하지 않았으면 null */
    @Column(name = "question_option", length = 20)
    private String questionOption;

    @Column(name = "content", nullable = false, length = 120)
    private String content;

    @Column(name = "like_count", nullable = false)
    private int likeCount;

    @Column(name = "funny_count", nullable = false)
    private int funnyCount;

    @Column(name = "fire_count", nullable = false)
    private int fireCount;

    @Column(name = "report_count", nullable = false)
    private int reportCount;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungePost() {
    }

    @Builder
    public LoungePost(String deviceId, Campus campus, String nickname, String authorToken,
                      String question, String questionOption, String content, LocalDateTime createdAt) {
        this.deviceId = deviceId;
        this.campus = campus;
        this.nickname = nickname;
        this.authorToken = authorToken;
        this.question = question;
        this.questionOption = questionOption;
        this.content = content;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    public int getTotalReactions() {
        return likeCount + funnyCount + fireCount;
    }

    public boolean isVisibleSince(LocalDateTime since) {
        return !deleted && !hidden && !createdAt.isBefore(since);
    }

    public void incrementReaction(LoungeReactionType type) {
        switch (type) {
            case LIKE -> likeCount++;
            case FUNNY -> funnyCount++;
            case FIRE -> fireCount++;
        }
    }

    public void decrementReaction(LoungeReactionType type) {
        switch (type) {
            case LIKE -> likeCount = Math.max(0, likeCount - 1);
            case FUNNY -> funnyCount = Math.max(0, funnyCount - 1);
            case FIRE -> fireCount = Math.max(0, fireCount - 1);
        }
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
