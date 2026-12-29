package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 어드민에서 고치기 전의 시내버스 시간표 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "city_bus_timetable_history")
@Entity
public class CityBusTimetableHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    private String routeId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String timetable;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public CityBusTimetableHistory(String routeId, String timetable, LocalDateTime createdAt) {
        this.routeId = routeId;
        this.timetable = timetable;
        this.createdAt = createdAt;
    }
}
