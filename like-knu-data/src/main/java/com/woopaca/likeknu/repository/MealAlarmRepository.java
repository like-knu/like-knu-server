package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.MealAlarm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MealAlarmRepository extends JpaRepository<MealAlarm, Long> {

    @Query("SELECT a FROM MealAlarm a JOIN FETCH a.cafeteria WHERE a.device.id = :deviceId ORDER BY a.mealType")
    List<MealAlarm> findAllByDeviceId(@Param("deviceId") String deviceId);

    @Query("SELECT a FROM MealAlarm a JOIN FETCH a.device JOIN FETCH a.cafeteria WHERE a.mealType = :mealType")
    List<MealAlarm> findAllByMealType(@Param("mealType") MealType mealType);
}
