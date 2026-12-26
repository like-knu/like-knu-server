package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.schedule.MonthlyScheduleResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(ScheduleService.class)
class ScheduleServiceTest {

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private AcademicCalendarRepository academicCalendarRepository;

    @Test
    @DisplayName("월별 조회는 그 달과 기간이 겹치는 일정을 시작일 순, 같은 날 시작하면 긴 일정 순으로 반환한다")
    void getMonthlySchedulesReturnsOverlappingSchedules() {
        save("이전 달에 시작", LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 2));
        save("기말고사", LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18));
        save("종강", LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 18));
        save("성적입력", LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 23));
        save("다음 해로 이어짐", LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 3));
        save("이전 달에만 있음", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        save("다음 달에만 있음", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 1));

        MonthlyScheduleResponse response = scheduleService.getMonthlySchedules(YearMonth.of(2026, 12));

        assertThat(response.yearMonth()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(response.schedules())
                .extracting(ScheduleDto::contents)
                .containsExactly("이전 달에 시작", "기말고사", "성적입력", "종강", "다음 해로 이어짐");
        assertThat(response.schedules().get(0).scheduleId()).isNotBlank();
        assertThat(response.firstYearMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(response.lastYearMonth()).isEqualTo(YearMonth.of(2027, 1));
    }

    @Test
    @DisplayName("학사일정이 하나도 없으면 빈 목록과 null 범위를 반환한다")
    void getMonthlySchedulesWhenEmpty() {
        MonthlyScheduleResponse response = scheduleService.getMonthlySchedules(YearMonth.of(2026, 12));

        assertThat(response.schedules()).isEmpty();
        assertThat(response.firstYearMonth()).isNull();
        assertThat(response.lastYearMonth()).isNull();
    }

    @Test
    @DisplayName("검색은 다가오는 일정을 가까운 순으로, 지난 일정을 최근 순으로 나눠 반환한다")
    void searchSchedulesSplitsUpcomingAndPast() {
        LocalDate today = LocalDate.of(2026, 12, 21);
        save("2025학년도 2학기 기말고사 기간", LocalDate.of(2025, 12, 15), LocalDate.of(2025, 12, 19));
        save("2026학년도 1학기 기말고사 기간", LocalDate.of(2026, 6, 11), LocalDate.of(2026, 6, 17));
        save("2026학년도 2학기 기말고사 기간", LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 21));
        save("2027학년도 1학기 기말고사 기간", LocalDate.of(2027, 6, 11), LocalDate.of(2027, 6, 17));
        save("2학기 종강", LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 18));

        ScheduleSearchResponse response = scheduleService.searchSchedules("기말고사", today);

        assertThat(response.keyword()).isEqualTo("기말고사");
        assertThat(response.upcoming())
                .extracting(ScheduleDto::contents)
                .containsExactly("2026학년도 2학기 기말고사 기간", "2027학년도 1학기 기말고사 기간");
        assertThat(response.past())
                .extracting(ScheduleDto::contents)
                .containsExactly("2026학년도 1학기 기말고사 기간", "2025학년도 2학기 기말고사 기간");
    }

    @Test
    @DisplayName("검색어의 %는 와일드카드가 아닌 글자로 검색한다")
    void searchSchedulesEscapesWildcard() {
        save("2학기 수업일수 3/4선", LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 24));

        ScheduleSearchResponse response = scheduleService.searchSchedules("%", LocalDate.of(2026, 12, 21));

        assertThat(response.upcoming()).isEmpty();
        assertThat(response.past()).isEmpty();
    }

    private void save(String contents, LocalDate startDate, LocalDate endDate) {
        academicCalendarRepository.save(AcademicCalendar.builder()
                .contents(contents)
                .startDate(startDate)
                .endDate(endDate)
                .build());
    }
}
