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
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 한 사람당 한 주에 한 줄, 그 주에 가장 잘한 기록만 남긴다.
 */
@Getter
@Table(
        name = "tray_stacking_record",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_tray_stacking_record_device_week",
                columnNames = {"device_id", "week_start"}
        )
)
@Entity
public class TrayStackingRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    /** 그 주의 월요일 */
    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    /** 그 주에 처음 기록을 남길 때의 캠퍼스. 순위가 높은 캠퍼스로 옮겨 다니지 못하도록 한 주 동안 바꾸지 않는다. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "campus", nullable = false, length = 20)
    private Campus campus;

    @Column(name = "floors", nullable = false)
    private int floors;

    /** 딱 맞춘 횟수 */
    @Column(name = "perfects", nullable = false)
    private int perfects;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected TrayStackingRecord() {
    }

    @Builder
    public TrayStackingRecord(String deviceId, LocalDate weekStart, Campus campus,
                              int floors, int perfects, LocalDateTime updatedAt) {
        this.deviceId = deviceId;
        this.weekStart = weekStart;
        this.campus = campus;
        this.floors = floors;
        this.perfects = perfects;
        this.updatedAt = updatedAt;
    }

    public void updateIfBetter(int floors, int perfects, LocalDateTime now) {
        if (floors > this.floors || (floors == this.floors && perfects > this.perfects)) {
            this.floors = floors;
            this.perfects = perfects;
            this.updatedAt = now;
        }
    }
}
