package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.utils.DateTimeUtils;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Getter
@Entity
public class Cafeteria extends BaseEntity {

    private static final Pattern END_TIME = Pattern.compile("~\\s*([01]?\\d|2[0-3]):([0-5]\\d)");

    private String cafeteriaName;

    private String weekdayBreakfast;

    private String weekdayLunch;

    private String weekdayDinner;

    private String weekendBreakfast;

    private String weekendLunch;

    private String weekendDinner;

    @Enumerated(EnumType.STRING)
    private Campus campus;

    private Integer sequence;

    @OneToMany(mappedBy = "cafeteria")
    private List<Menu> menus = new ArrayList<>();

    protected Cafeteria() {
    }

    @Builder
    public Cafeteria(String cafeteriaName, String weekdayBreakfast, String weekdayLunch, String weekdayDinner, String weekendBreakfast, String weekendLunch, String weekendDinner, Campus campus, Integer sequence) {
        this.cafeteriaName = cafeteriaName;
        this.weekdayBreakfast = weekdayBreakfast;
        this.weekdayLunch = weekdayLunch;
        this.weekdayDinner = weekdayDinner;
        this.weekendBreakfast = weekendBreakfast;
        this.weekendLunch = weekendLunch;
        this.weekendDinner = weekendDinner;
        this.campus = campus;
        this.sequence = sequence;
    }

    /**
     * 평일이나 주말 중 하루라도 해당 끼니를 운영하는지 여부
     */
    public boolean serves(MealType mealType) {
        return switch (mealType) {
            case BREAKFAST -> weekdayBreakfast != null || weekendBreakfast != null;
            case LUNCH -> weekdayLunch != null || weekendLunch != null;
            case DINNER -> weekdayDinner != null || weekendDinner != null;
        };
    }

    public boolean isOperate(MealType mealType, LocalDate date) {
        String operatingTime = getOperatingTime(mealType, date);
        return operatingTime != null;
    }

    /**
     * 주어진 시각에 보여줄 끼니. 그날 운영하는 끼니 중 아직 끝나지 않은 첫 끼니이고, 모두 끝났으면 마지막 끼니다.
     * 그날 운영하는 끼니가 없으면 시간대에 맞는 끼니를 반환한다.
     */
    public MealType getCurrentMealType(LocalDateTime dateTime) {
        LocalDate date = dateTime.toLocalDate();
        MealType lastMealType = null;
        for (MealType mealType : MealType.values()) {
            LocalTime endTime = parseEndTime(getOperatingTime(mealType, date));
            if (endTime == null) {
                continue;
            }
            if (!dateTime.toLocalTime().isAfter(endTime)) {
                return mealType;
            }
            lastMealType = mealType;
        }
        return lastMealType != null ? lastMealType : MealType.at(dateTime);
    }

    private static LocalTime parseEndTime(String operatingTime) {
        if (operatingTime == null) {
            return null;
        }
        Matcher matcher = END_TIME.matcher(operatingTime);
        return matcher.find() ? LocalTime.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))) : null;
    }

    public String getOperatingTime(MealType mealType, LocalDate date) {
        if (DateTimeUtils.isWeekend(date)) {
            if (mealType.equals(MealType.BREAKFAST)) {
                return weekendBreakfast;
            }
            if (mealType.equals(MealType.LUNCH)) {
                return weekendLunch;
            }
            if (mealType.equals(MealType.DINNER))
                return weekendDinner;
        } else {
            if (mealType.equals(MealType.BREAKFAST)) {
                return weekdayBreakfast;
            }
            if (mealType.equals(MealType.LUNCH)) {
                return weekdayLunch;
            }
            if (mealType.equals(MealType.DINNER)) {
                return weekdayDinner;
            }
        }
        return null;
    }
}
