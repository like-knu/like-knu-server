package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.DataReportReason;
import com.woopaca.likeknu.DataReportTargetType;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 앱에 표시된 정보가 틀렸거나 빠졌다는 제보. 확인한 뒤 직접 반영한다.
 */
@Getter
@Table(name = "data_report")
@Entity
public class DataReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "target_type", nullable = false, length = 30)
    private DataReportTargetType targetType;

    /** 찾는 대상이 없어서 보낸 제보면 null. */
    @Column(name = "target_id", length = 60)
    private String targetId;

    /** 제보 당시의 대상 이름. */
    @Column(name = "target_name", length = 100)
    private String targetName;

    /** 제보할 때 보고 있던 내용. 식당메뉴면 날짜. */
    @Column(name = "target_detail", length = 100)
    private String targetDetail;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "campus", nullable = false, length = 20)
    private Campus campus;

    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reason", nullable = false, length = 20)
    private DataReportReason reason;

    /** 유형만 고르고 보냈으면 null. */
    @Column(name = "content", length = 200)
    private String content;

    @Column(name = "handled", nullable = false)
    private boolean handled;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected DataReport() {
    }

    @Builder
    public DataReport(DataReportTargetType targetType, String targetId, String targetName, String targetDetail,
                      Campus campus, String deviceId, DataReportReason reason, String content) {
        this.targetType = targetType;
        this.targetId = targetId;
        this.targetName = targetName;
        this.targetDetail = targetDetail;
        this.campus = campus;
        this.deviceId = deviceId;
        this.reason = reason;
        this.content = content;
        this.createdAt = LocalDateTime.now();
    }

    public void changeHandled(boolean handled) {
        this.handled = handled;
    }
}
