package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI가 공지 이미지에서 옮긴 글자
 */
@Getter
@Table(name = "announcement_image_content")
@Entity
public class AnnouncementImageContent {

    @Id
    @Column(name = "announcement_id", length = 60)
    private String announcementId;

    /** 이미지를 읽을 때의 공지 제목. 지금 제목과 다르면 이미지도 바뀌었을 수 있다. */
    @Column(name = "title", nullable = false, length = 100)
    private String title;

    /** 글자를 찾지 못했으면 빈 문자열 */
    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "unread_count", nullable = false)
    private int unreadCount;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    protected AnnouncementImageContent() {
    }

    @Builder
    public AnnouncementImageContent(String announcementId, String title, String content, int unreadCount,
                                    LocalDateTime fetchedAt) {
        this.announcementId = announcementId;
        this.title = title;
        this.content = content;
        this.unreadCount = unreadCount;
        this.fetchedAt = fetchedAt;
    }
}
