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

/**
 * 같은 닉네임은 한 번만 신고할 수 있고, 닉네임을 바꾸면 다시 신고할 수 있다.
 */
@Getter
@Table(
        name = "tray_stacking_nickname_report",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_tray_stacking_nickname_report",
                columnNames = {"device_id", "nickname", "reporter_device_id"}
        )
)
@Entity
public class TrayStackingNicknameReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 신고받은 참가자 */
    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    @Column(name = "nickname", nullable = false, length = 40)
    private String nickname;

    @Column(name = "reporter_device_id", nullable = false, length = 36)
    private String reporterDeviceId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected TrayStackingNicknameReport() {
    }

    public TrayStackingNicknameReport(String deviceId, String nickname, String reporterDeviceId, LocalDateTime createdAt) {
        this.deviceId = deviceId;
        this.nickname = nickname;
        this.reporterDeviceId = reporterDeviceId;
        this.createdAt = createdAt;
    }
}
