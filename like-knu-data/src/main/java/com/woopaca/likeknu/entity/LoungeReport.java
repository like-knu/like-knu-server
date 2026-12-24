package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.LoungeReportTargetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Table(
        name = "lounge_report",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_report_target_reporter",
                columnNames = {"target_type", "target_id", "reporter_device_id"}
        )
)
@Entity
public class LoungeReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    private LoungeReportTargetType targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(name = "reporter_device_id", nullable = false, length = 64)
    private String reporterDeviceId;

    @Column(name = "reason", nullable = false, length = 100)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    /** 어드민에서 확인하고 처리했는지 여부 */
    @Column(name = "handled", nullable = false)
    private boolean handled;

    protected LoungeReport() {
    }

    @Builder
    public LoungeReport(LoungeReportTargetType targetType, Long targetId,
                        String reporterDeviceId, String reason, LocalDateTime createdAt) {
        this.targetType = targetType;
        this.targetId = targetId;
        this.reporterDeviceId = reporterDeviceId;
        this.reason = reason;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    public void markHandled() {
        this.handled = true;
    }
}
