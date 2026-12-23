package com.woopaca.likeknu.controller.dto.mealalarm;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.MealAlarm;

import java.util.List;

/**
 * 구독한 끼니가 없으면 cafeteriaId와 cafeteriaName은 null, mealTypes는 빈 목록이다.
 */
public record MealAlarmResponse(String cafeteriaId, String cafeteriaName, List<MealType> mealTypes) {

    public static MealAlarmResponse from(List<MealAlarm> alarms) {
        if (alarms.isEmpty()) {
            return new MealAlarmResponse(null, null, List.of());
        }
        Cafeteria cafeteria = alarms.get(0).getCafeteria();
        List<MealType> mealTypes = alarms.stream()
                .map(MealAlarm::getMealType)
                .sorted()
                .toList();
        return new MealAlarmResponse(cafeteria.getId(), cafeteria.getCafeteriaName(), mealTypes);
    }
}
