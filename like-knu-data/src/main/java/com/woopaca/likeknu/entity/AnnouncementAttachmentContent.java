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
 * 챗봇이 공지의 첨부파일에서 읽은 글자
 */
@Getter
@Table(name = "announcement_attachment_content")
@Entity
public class AnnouncementAttachmentContent {

    @Id
    @Column(name = "announcement_id", length = 60)
    private String announcementId;

    /** 첨부파일을 읽을 때의 공지 제목. 지금 제목과 다르면 파일도 바뀌었을 수 있다. */
    @Column(name = "title", nullable = false, length = 100)
    private String title;

    /** 읽은 파일의 이름과 글자. 읽은 파일이 없으면 빈 문자열 */
    @Column(name = "content", nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    /** 읽지 못한 파일 이름. 줄바꿈으로 구분한다. */
    @Column(name = "unread_names", columnDefinition = "TEXT")
    private String unreadNames;

    @Column(name = "fetched_at", nullable = false)
    private LocalDateTime fetchedAt;

    protected AnnouncementAttachmentContent() {
    }

    @Builder
    public AnnouncementAttachmentContent(String announcementId, String title, String content,
                                         List<String> unreadNames, LocalDateTime fetchedAt) {
        this.announcementId = announcementId;
        this.title = title;
        this.content = content;
        this.unreadNames = unreadNames.isEmpty() ? null : String.join("\n", unreadNames);
        this.fetchedAt = fetchedAt;
    }

    public List<String> getUnreadFileNames() {
        return unreadNames == null ? List.of() : List.of(unreadNames.split("\n"));
    }
}
