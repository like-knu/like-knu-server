package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.MealType;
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

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Table(
        name = "meal_alarm_send",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_meal_alarm_send_cafeteria_meal_date",
                columnNames = {"cafeteria_id", "meal_type", "send_date"}
        )
)
@Entity
public class MealAlarmSend {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cafeteria_id", nullable = false, length = 60)
    private String cafeteriaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false)
    private MealType mealType;

    @Column(name = "send_date", nullable = false)
    private LocalDate sendDate;

    @Column(name = "recipient_count", nullable = false)
    private int recipientCount;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected MealAlarmSend() {
    }

    public MealAlarmSend(String cafeteriaId, MealType mealType, LocalDate sendDate, int recipientCount) {
        this.cafeteriaId = cafeteriaId;
        this.mealType = mealType;
        this.sendDate = sendDate;
        this.recipientCount = recipientCount;
        this.createdAt = LocalDateTime.now();
    }
}
