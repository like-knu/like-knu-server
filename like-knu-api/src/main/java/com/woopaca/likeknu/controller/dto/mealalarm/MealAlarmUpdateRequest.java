package com.woopaca.likeknu.controller.dto.mealalarm;

import com.woopaca.likeknu.MealType;

import java.util.Set;

public record MealAlarmUpdateRequest(String deviceId, String cafeteriaId, Set<MealType> mealTypes) {
}
