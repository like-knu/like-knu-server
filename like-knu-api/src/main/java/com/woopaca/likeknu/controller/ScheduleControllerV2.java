package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.schedule.MonthlyScheduleResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.service.ScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/v2/schedules")
@RequiredArgsConstructor
public class ScheduleControllerV2 {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    // academic_calendar.contents 컬럼 길이
    private static final int MAX_KEYWORD_LENGTH = 30;

    private final ScheduleService scheduleService;

    /**
     * 한 달 동안의 학사일정 조회
     *
     * @param yearMonth 조회할 달(yyyy-MM)
     */
    @GetMapping
    public ResponseDto<MonthlyScheduleResponse> getMonthlySchedules(
            @RequestParam(name = "yearMonth", required = false) String yearMonth
    ) {
        return ResponseDto.of(scheduleService.getMonthlySchedules(parseYearMonth(yearMonth)));
    }

    /**
     * 내용으로 학사일정 검색
     *
     * @param keyword 검색어 - 앞뒤 공백을 지운 뒤 1~30자
     */
    @GetMapping("/search")
    public ResponseDto<ScheduleSearchResponse> searchSchedules(
            @RequestParam(name = "keyword", required = false) String keyword
    ) {
        if (!StringUtils.hasText(keyword) || keyword.strip().length() > MAX_KEYWORD_LENGTH) {
            throw new BusinessException("Invalid keyword");
        }

        return ResponseDto.of(scheduleService.searchSchedules(keyword.strip(), LocalDate.now(SEOUL)));
    }

    private YearMonth parseYearMonth(String yearMonth) {
        if (!StringUtils.hasText(yearMonth)) {
            return YearMonth.now(SEOUL);
        }

        try {
            return YearMonth.parse(yearMonth);
        } catch (DateTimeParseException exception) {
            throw new BusinessException("Invalid yearMonth");
        }
    }
}
