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
 * 알림을 보낼 학사일정을 고르는 규칙. 일정 내용에 keyword가 들어 있으면 보낸다.
 */
@Getter
@Table(
        name = "schedule_alarm_rule",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_schedule_alarm_rule_keyword",
                columnNames = "keyword"
        )
)
@Entity
public class ScheduleAlarmRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "keyword", nullable = false, length = 40)
    private String keyword;

    /** 놓치면 안 되는 마감이 있는 일정인지. 마지막 날에도 알림을 보낸다. */
    @Column(name = "deadline", nullable = false)
    private boolean deadline;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ScheduleAlarmRule() {
    }

    public ScheduleAlarmRule(String keyword, boolean deadline, boolean active) {
        this.keyword = keyword;
        this.deadline = deadline;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }

    public boolean matches(AcademicCalendar calendar) {
        return calendar.getContents().contains(keyword);
    }
}
