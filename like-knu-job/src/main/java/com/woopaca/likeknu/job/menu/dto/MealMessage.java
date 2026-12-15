package com.woopaca.likeknu.job.menu.dto;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;

import java.util.List;

@Builder
public record MealMessage(@NotNull Campus campus,
                          @NotBlank String cafeteria,
                          @NotNull MealType mealType,
                          @NotEmpty List<MenuMessage> menus) {
}
