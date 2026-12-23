package com.woopaca.likeknu;

import java.time.DayOfWeek;

public enum LoungeQuestionDayType {

    MONDAY(DayOfWeek.MONDAY, 1),

    /** 화, 수, 목요일 */
    MIDWEEK(DayOfWeek.TUESDAY, 3),

    FRIDAY(DayOfWeek.FRIDAY, 1),

    /** 토, 일요일 */
    WEEKEND(DayOfWeek.SATURDAY, 2);

    private final DayOfWeek firstDay;
    private final int daysPerWeek;

    LoungeQuestionDayType(DayOfWeek firstDay, int daysPerWeek) {
        this.firstDay = firstDay;
        this.daysPerWeek = daysPerWeek;
    }

    public static LoungeQuestionDayType from(DayOfWeek dayOfWeek) {
        return switch (dayOfWeek) {
            case MONDAY -> MONDAY;
            case TUESDAY, WEDNESDAY, THURSDAY -> MIDWEEK;
            case FRIDAY -> FRIDAY;
            case SATURDAY, SUNDAY -> WEEKEND;
        };
    }

    /** week번째 주의 dayOfWeek가 이 구분에 해당하는 날 중 몇 번째 날인지 센다. */
    public long sequenceOf(long week, DayOfWeek dayOfWeek) {
        return week * daysPerWeek + dayOfWeek.getValue() - firstDay.getValue();
    }
}
