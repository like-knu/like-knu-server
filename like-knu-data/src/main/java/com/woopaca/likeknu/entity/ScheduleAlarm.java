package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Table(
        name = "schedule_alarm",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_schedule_alarm_device_timing",
                columnNames = {"device_id", "timing"}
        )
)
@Entity
public class ScheduleAlarm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(name = "timing", nullable = false, length = 20)
    private ScheduleAlarmTiming timing;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ScheduleAlarm() {
    }

    public ScheduleAlarm(Device device, ScheduleAlarmTiming timing) {
        this.device = device;
        this.timing = timing;
        this.createdAt = LocalDateTime.now();
    }
}
