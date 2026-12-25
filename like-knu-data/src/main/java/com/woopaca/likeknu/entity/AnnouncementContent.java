package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 챗봇이 원문에서 읽은 공지 본문
 */
@Getter
@Table(name = "announcement_content")
@Entity
public class AnnouncementContent {

    @Id
    @Column(name = "announcement_id", length = 60)
    private String announcementId;

    /** 본문을 읽을 때의 공지 제목. 지금 제목과 다르면 본문도 고쳐졌을 수 있다. */
    @Column(name = "title", nullable = false, length = 100)
    private String title;

    /** 본문 글자. 이미지나 첨부파일만 있는 공지는 빈 문자열 */
    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "has_image", nullable = false)
    private boolean hasImage;

    /** 첨부파일 이름. 줄바꿈으로 구분한다. */
    @Column(name = "attachments", columnDefinition = "TEXT")
    private String attachments;

    /** 학교 홈페이지에서 삭제된 공지. 본문은 빈 문자열이다. */
    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    protected AnnouncementContent() {
    }

    @Builder
    public AnnouncementContent(String announcementId, String title, String content, boolean hasImage,
                               List<String> attachments, boolean deleted, LocalDateTime fetchedAt) {
        this.announcementId = announcementId;
        this.title = title;
        this.content = content;
        this.hasImage = hasImage;
        this.attachments = attachments.isEmpty() ? null : String.join("\n", attachments);
        this.deleted = deleted;
        this.fetchedAt = fetchedAt;
    }

    public List<String> getAttachmentNames() {
        return attachments == null ? List.of() : List.of(attachments.split("\n"));
    }
}
