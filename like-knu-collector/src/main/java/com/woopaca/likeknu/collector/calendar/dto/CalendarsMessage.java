package com.woopaca.likeknu.collector.calendar.dto;

import java.time.YearMonth;
import java.util.List;
import java.util.Set;

/**
 * @param completeMonths 그 달에 걸친 일정을 빠짐없이 수집한 달. 여기에 없는 달은 수집 결과로 일정이 사라졌다고 판단하면 안 된다.
 */
public record CalendarsMessage(List<AcademicCalendarDto> calendars, Set<YearMonth> completeMonths) {
}
