package com.woopaca.likeknu.job.menu.dto;

import com.woopaca.likeknu.collector.menu.dto.MenuDto;

import java.time.LocalDate;

public record MenuMessage(LocalDate date, String menu, String mealType) {

    public static MenuMessage of(MenuDto menu, String mealType) {
        return new MenuMessage(menu.date(), menu.menu(), mealType);
    }
}
