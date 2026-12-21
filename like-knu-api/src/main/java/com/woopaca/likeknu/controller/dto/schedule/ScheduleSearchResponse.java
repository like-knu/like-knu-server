package com.woopaca.likeknu.controller.dto.schedule;

import java.util.List;

/**
 * @param keyword 검색어
 * @param upcoming 아직 끝나지 않은 일정(진행 중 포함). 시작일이 이른 순
 * @param past 이미 끝난 일정. 최근에 끝난 순
 */
public record ScheduleSearchResponse(
        String keyword,
        List<ScheduleDto> upcoming,
        List<ScheduleDto> past
) {
}
