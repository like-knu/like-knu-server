package com.woopaca.likeknu.controller.dto.menu;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.service.mealalarm.MealAlarmService;

import java.util.List;

public record CafeteriaListResponse(String cafeteriaId, String cafeteriaName, List<MealType> alarmMealTypes) {

    public static CafeteriaListResponse from(Cafeteria cafeteria) {
        return new CafeteriaListResponse(
                cafeteria.getId(),
                cafeteria.getCafeteriaName(),
                MealAlarmService.alarmMealTypesOf(cafeteria)
        );
    }
}
