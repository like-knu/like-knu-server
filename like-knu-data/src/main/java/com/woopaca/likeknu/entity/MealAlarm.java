package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.MealType;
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

import java.time.LocalDateTime;

@Getter
@Table(
        name = "meal_alarm",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_meal_alarm_device_meal",
                columnNames = {"device_id", "meal_type"}
        )
)
@Entity
public class MealAlarm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false)
    private MealType mealType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cafeteria_id", nullable = false)
    private Cafeteria cafeteria;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected MealAlarm() {
    }

    public MealAlarm(Device device, MealType mealType, Cafeteria cafeteria) {
        this.device = device;
        this.mealType = mealType;
        this.cafeteria = cafeteria;
        this.createdAt = LocalDateTime.now();
    }

    public void changeCafeteria(Cafeteria cafeteria) {
        this.cafeteria = cafeteria;
    }
}
