package com.woopaca.likeknu.collector.bus;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * @param weekdayTimes 평일 시간
 * @param otherTimes   평일이 아닌 날의 시간. 키는 "주말", "방학 평일"처럼 운영자에게 보여 줄 이름이다.
 */
public record BusTimetable(List<LocalTime> weekdayTimes, Map<String, List<LocalTime>> otherTimes) {

    /** 평일과 시간이 다른 날의 이름 */
    public List<String> findDifferentDays() {
        return otherTimes.entrySet()
                .stream()
                .filter(entry -> !entry.getValue().equals(weekdayTimes))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }
}
