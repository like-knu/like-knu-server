package com.woopaca.likeknu.entity;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;

/**
 * 날짜 없이 저장한 버스 시간을 운행일에 맞춰 계산한다. 새벽 4시 전 시간은 전날 막차 쪽으로 본다.
 */
public final class OperatingDay {

    private static final LocalTime START_TIME = LocalTime.of(4, 0);

    private OperatingDay() {
    }

    /** 23시 50분에 보는 0시 5분은 다음 날이다. */
    public static LocalDateTime toDateTime(LocalTime time, LocalDateTime now) {
        boolean isNextDay = time.isBefore(START_TIME) && !now.toLocalTime().isBefore(START_TIME);
        return now.toLocalDate().plusDays(isNextDay ? 1 : 0).atTime(time);
    }

    /** 지금부터 남은 분. 이미 지났으면 음수다. */
    public static long remainingMinutes(LocalTime time, LocalTime now) {
        LocalDateTime currentDateTime = LocalDate.EPOCH.atTime(now);
        return Duration.between(currentDateTime, toDateTime(time, currentDateTime)).toMinutes();
    }

    /** 실제로 다니는 순서 */
    public static Comparator<LocalTime> order(LocalTime now) {
        LocalDateTime currentDateTime = LocalDate.EPOCH.atTime(now);
        return Comparator.comparing(time -> toDateTime(time, currentDateTime));
    }
}
