package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.schedule.MonthlyScheduleResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.exception.ExceptionControllerAdvice;
import com.woopaca.likeknu.service.ScheduleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("ScheduleControllerV2 테스트")
@WithMockUser
@WebMvcTest(controllers = ScheduleControllerV2.class)
@Import(ExceptionControllerAdvice.class)
class ScheduleControllerV2Test {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ScheduleService scheduleService;

    @DisplayName("월별 학사일정 조회에 성공하면 날짜를 ISO 형식으로 반환한다")
    @Test
    void should_success_when_fetchMonthlySchedules() throws Exception {
        ScheduleDto schedule = new ScheduleDto("schedule-1", "2학기 성적입력 기간",
                LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 23));
        given(scheduleService.getMonthlySchedules(YearMonth.of(2026, 12)))
                .willReturn(new MonthlyScheduleResponse(YearMonth.of(2026, 12), List.of(schedule),
                        YearMonth.of(2026, 3), YearMonth.of(2027, 2)));

        mockMvc.perform(get("/api/v2/schedules").queryParam("yearMonth", "2026-12"))
                .andExpectAll(
                        status().isOk(),
                        jsonPath("$.data.body.yearMonth").value("2026-12"),
                        jsonPath("$.data.body.schedules[0].scheduleId").value("schedule-1"),
                        jsonPath("$.data.body.schedules[0].contents").value("2학기 성적입력 기간"),
                        jsonPath("$.data.body.schedules[0].startDate").value("2026-12-18"),
                        jsonPath("$.data.body.schedules[0].endDate").value("2026-12-23"),
                        jsonPath("$.data.body.firstYearMonth").value("2026-03"),
                        jsonPath("$.data.body.lastYearMonth").value("2027-02")
                );
    }

    @DisplayName("yearMonth 형식이 잘못되면 입력값을 응답에 담지 않고 400을 반환한다")
    @Test
    void should_fail_when_yearMonthIsInvalid() throws Exception {
        mockMvc.perform(get("/api/v2/schedules").queryParam("yearMonth", "<script>alert(1)</script>"))
                .andExpectAll(
                        status().isBadRequest(),
                        content().string("Invalid yearMonth")
                );

        verifyNoInteractions(scheduleService);
    }

    @DisplayName("yearMonth를 생략하면 이번 달을 조회한다")
    @Test
    void should_fetchCurrentMonth_when_yearMonthIsMissing() throws Exception {
        given(scheduleService.getMonthlySchedules(any()))
                .willReturn(new MonthlyScheduleResponse(YearMonth.of(2026, 12), List.of(), null, null));

        mockMvc.perform(get("/api/v2/schedules"))
                .andExpect(status().isOk());
    }

    @DisplayName("학사일정 검색에 성공하면 다가오는 일정과 지난 일정을 나눠 반환한다")
    @Test
    void should_success_when_searchSchedules() throws Exception {
        ScheduleDto upcoming = new ScheduleDto("schedule-2", "2027학년도 1학기 기말고사 기간",
                LocalDate.of(2027, 6, 11), LocalDate.of(2027, 6, 17));
        ScheduleDto past = new ScheduleDto("schedule-1", "2026학년도 1학기 기말고사 기간",
                LocalDate.of(2026, 6, 11), LocalDate.of(2026, 6, 17));
        given(scheduleService.searchSchedules(eq("기말고사"), any(LocalDate.class)))
                .willReturn(new ScheduleSearchResponse("기말고사", List.of(upcoming), List.of(past)));

        mockMvc.perform(get("/api/v2/schedules/search").queryParam("keyword", "  기말고사 "))
                .andExpectAll(
                        status().isOk(),
                        jsonPath("$.data.body.keyword").value("기말고사"),
                        jsonPath("$.data.body.upcoming[0].scheduleId").value("schedule-2"),
                        jsonPath("$.data.body.upcoming[0].startDate").value("2027-06-11"),
                        jsonPath("$.data.body.past[0].scheduleId").value("schedule-1")
                );
    }

    @DisplayName("검색어가 비어 있거나 30자를 넘으면 400을 반환한다")
    @Test
    void should_fail_when_keywordIsInvalid() throws Exception {
        mockMvc.perform(get("/api/v2/schedules/search").queryParam("keyword", "   "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v2/schedules/search"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v2/schedules/search").queryParam("keyword", "가".repeat(31)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(scheduleService);
    }
}
