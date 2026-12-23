package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Domain;
import com.woopaca.likeknu.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Table(name = "notification")
@Entity
public class Notification {

    @Id
    private String id;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 40)
    private NotificationType type;

    @Column(nullable = false)
    private String notificationTitle;

    @Column(nullable = false)
    private String notificationBody;

    @Column(nullable = false)
    private LocalDateTime notificationDate;

    @Column(nullable = false)
    private String notificationUrl;

    /** 알림이 가리키는 대상의 ID. 대상의 종류는 type으로 구분한다. */
    @Column(name = "target_id", length = 60)
    private String targetId;

    /** 이 시각이 지나면 알림 내역에서 보여주지 않는다. null이면 기본 보관 기간을 따른다. */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    protected Notification() {
    }

    @Builder
    public Notification(NotificationType type, String notificationTitle, String notificationBody,
                        LocalDateTime notificationDate, String notificationUrl, String targetId,
                        LocalDateTime expiresAt) {
        this.id = String.join("", Domain.NOTIFICATION.toString().toLowerCase(), "_",
                UUID.randomUUID().toString().replace("-", ""));
        this.type = type;
        this.notificationTitle = notificationTitle;
        this.notificationBody = notificationBody;
        this.notificationDate = notificationDate;
        this.notificationUrl = notificationUrl;
        this.targetId = targetId;
        this.expiresAt = expiresAt;
    }

    public static Notification create(NotificationType type, String title, String body, String url,
                                      String targetId, LocalDateTime expiresAt) {
        return Notification.builder()
                .type(type)
                .notificationTitle(title)
                .notificationBody(body)
                .notificationDate(LocalDateTime.now())
                .notificationUrl(url == null ? "" : url)
                .targetId(targetId)
                .expiresAt(expiresAt)
                .build();
    }
}
