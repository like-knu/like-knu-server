package com.woopaca.likeknu.controller.dto.menu;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Menu;
import lombok.Builder;

/**
 * @param rating 기기를 알려준 조회에만 담는 별점. 등록된 메뉴가 없는 끼니에는 없다.
 */
@Builder(toBuilder = true)
public record MealListResponse(String menuId, String mealType, String operatingTime, String menus,
                               @JsonInclude(JsonInclude.Include.NON_NULL) MenuRatingStatusResponse rating) {

    public static MealListResponse of(Menu menu, Cafeteria cafeteria) {
        MealType mealType = menu.getMealType();
        String operatingTime = cafeteria.getOperatingTime(mealType, menu.getMenuDate());
        return MealListResponse.builder()
                .menuId(menu.getId())
                .mealType(mealType.getKorean())
                .operatingTime(operatingTime)
                .menus(menu.getMenus())
                .build();
    }

    public static MealListResponse empty(MealType mealType, String operatingTime) {
        return MealListResponse.builder()
                .mealType(mealType.getKorean())
                .operatingTime(operatingTime)
                .build();
    }

    public MealListResponse withRating(MenuRatingStatusResponse rating) {
        return toBuilder().rating(rating).build();
    }
}
