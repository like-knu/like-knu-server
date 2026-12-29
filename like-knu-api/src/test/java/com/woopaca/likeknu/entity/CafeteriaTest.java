package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.MealType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class CafeteriaTest {

    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 29);
    private static final LocalDate SATURDAY = LocalDate.of(2027, 1, 2);

    @DisplayName("운영 시간이 끝날 때까지 그 끼니를 보여주고, 모두 끝나면 마지막 끼니를 보여준다")
    @ParameterizedTest
    @CsvSource({"08:00,BREAKFAST", "09:30,BREAKFAST", "10:00,BREAKFAST", "10:01,LUNCH",
            "13:30,LUNCH", "13:31,DINNER", "20:00,DINNER"})
    void followsOperatingTime(LocalTime time, MealType expected) {
        Cafeteria cafeteria = Cafeteria.builder()
                .weekdayBreakfast("09:00 ~ 10:00").weekdayLunch("11:40 ~ 13:30").weekdayDinner("17:40 ~ 19:00")
                .build();

        assertThat(cafeteria.getCurrentMealType(LocalDateTime.of(TUESDAY, time))).isEqualTo(expected);
    }

    @DisplayName("점심만 운영하는 식당은 하루 종일 점심을 보여준다")
    @ParameterizedTest
    @CsvSource({"08:00", "12:00", "18:00"})
    void showsOnlyServedMeal(LocalTime time) {
        Cafeteria cafeteria = Cafeteria.builder().weekdayLunch("11:30~13:30").build();

        assertThat(cafeteria.getCurrentMealType(LocalDateTime.of(TUESDAY, time))).isEqualTo(MealType.LUNCH);
    }

    @DisplayName("그날 운영하는 끼니가 없으면 시간대에 맞는 끼니를 보여준다")
    @ParameterizedTest
    @CsvSource({"08:00,BREAKFAST", "12:00,LUNCH", "18:00,DINNER"})
    void fallsBackToTimeOfDay(LocalTime time, MealType expected) {
        Cafeteria cafeteria = Cafeteria.builder().weekdayLunch("11:30 ~ 13:30").build();

        assertThat(cafeteria.getCurrentMealType(LocalDateTime.of(SATURDAY, time))).isEqualTo(expected);
    }
}
