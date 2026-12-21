package com.woopaca.likeknu.controller.dto.schedule;

import java.time.YearMonth;
import java.util.List;

/**
 * @param yearMonth 조회한 달
 * @param schedules 조회한 달과 기간이 겹치는 학사일정. 이전 달에 시작했거나 다음 달에 끝나는 일정도 포함한다.
 * @param firstYearMonth 학사일정이 있는 가장 이른 달. 학사일정이 없으면 null
 * @param lastYearMonth 학사일정이 있는 가장 늦은 달. 학사일정이 없으면 null
 */
public record MonthlyScheduleResponse(
        YearMonth yearMonth,
        List<ScheduleDto> schedules,
        YearMonth firstYearMonth,
        YearMonth lastYearMonth
) {
}
