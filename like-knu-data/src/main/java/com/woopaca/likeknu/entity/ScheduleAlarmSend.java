package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Table(
        name = "schedule_alarm_send",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_schedule_alarm_send_timing_date",
                columnNames = {"timing", "send_date"}
        )
)
@Entity
public class ScheduleAlarmSend {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(name = "timing", nullable = false, length = 20)
    private ScheduleAlarmTiming timing;

    @Column(name = "send_date", nullable = false)
    private LocalDate sendDate;

    @Column(name = "recipient_count", nullable = false)
    private int recipientCount;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ScheduleAlarmSend() {
    }

    public ScheduleAlarmSend(ScheduleAlarmTiming timing, LocalDate sendDate, int recipientCount) {
        this.timing = timing;
        this.sendDate = sendDate;
        this.recipientCount = recipientCount;
        this.createdAt = LocalDateTime.now();
    }
}
