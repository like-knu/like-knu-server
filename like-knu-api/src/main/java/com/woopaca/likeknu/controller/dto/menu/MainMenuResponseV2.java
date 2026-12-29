package com.woopaca.likeknu.controller.dto.menu;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import lombok.Builder;

import java.time.LocalDate;

@Builder
public record MainMenuResponseV2(String cafeteriaId, String cafeteriaName, String mealType, String operatingTime,
                                 String menus, LocalDate menuDate) {

    public static MainMenuResponseV2 of(Cafeteria cafeteria, MealType mealType, String operatingTime, String menus,
                                        LocalDate menuDate) {
        return MainMenuResponseV2.builder()
                .cafeteriaId(cafeteria.getId())
                .cafeteriaName(cafeteria.getCafeteriaName())
                .mealType(mealType.getKorean())
                .operatingTime(operatingTime)
                .menus(menus)
                .menuDate(menuDate)
                .build();
    }
}
