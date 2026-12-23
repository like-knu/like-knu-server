package com.woopaca.likeknu.collector.calendar;

import com.woopaca.likeknu.collector.calendar.dto.AcademicCalendarDto;
import com.woopaca.likeknu.collector.calendar.dto.CalendarsMessage;
import com.woopaca.likeknu.collector.calendar.scheduler.AcademicCalendarScheduleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AcademicCalendarScheduleServiceTest {

    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final AcademicCalendarRequestManager requestManager = mock(AcademicCalendarRequestManager.class);
    private final AcademicCalendarScheduleService service = new AcademicCalendarScheduleService(
            publisher, requestManager, new AcademicCalendarPageParser());

    @DisplayName("일정이 없거나 내용이 비었거나 다른 달의 일정이 온 달은 빠짐없이 수집한 달로 보지 않는다")
    @Test
    void completeMonths() {
        YearMonth current = YearMonth.now(ZoneId.of("Asia/Seoul"));
        when(requestManager.fetchAcademicCalendarPage(anyInt(), anyInt())).thenAnswer(invocation -> {
            YearMonth month = YearMonth.of(invocation.getArgument(0), invocation.<Integer>getArgument(1));
            if (month.equals(current.plusMonths(1))) {
                return page(month.getYear(), "");
            }
            if (month.equals(current.plusMonths(2))) {
                return page(month.getYear(), row(date(month), ""));
            }
            if (month.equals(current.plusMonths(3))) {
                return page(month.getYear(), row(date(month.plusMonths(1)), "다른 달 일정"));
            }
            return page(month.getYear(), row(date(month), "일정"));
        });

        service.schedulingAcademicCalendarProduce();

        ArgumentCaptor<CalendarsMessage> captor = ArgumentCaptor.forClass(CalendarsMessage.class);
        verify(publisher).publishEvent(captor.capture());
        assertThat(captor.getValue().completeMonths()).containsExactlyInAnyOrderElementsOf(IntStream.range(0, 12)
                .filter(offset -> offset < 1 || offset > 3)
                .mapToObj(current::plusMonths)
                .toList());
        assertThat(captor.getValue().calendars()).hasSize(10)
                .noneMatch(calendar -> calendar.contents().isBlank());
    }

    @DisplayName("해를 넘기는 일정은 어느 달에서 조회해도 같은 날짜로 읽는다")
    @Test
    void crossYearCalendar() {
        AcademicCalendarDto fromDecember = AcademicCalendarDto.of("2026", 12, "12.30 ~ 01.05", "일정");
        AcademicCalendarDto fromJanuary = AcademicCalendarDto.of("2027", 1, "12.30 ~ 01.05", "일정");

        assertThat(fromDecember).isEqualTo(fromJanuary);
        assertThat(fromDecember.startDate()).isEqualTo(LocalDate.of(2026, 12, 30));
        assertThat(fromDecember.endDate()).isEqualTo(LocalDate.of(2027, 1, 5));
    }

    private static String date(YearMonth month) {
        return String.format("%02d.15", month.getMonthValue());
    }

    private static String row(String date, String contents) {
        return "<tr><th>" + date + "</th><td><a class=\"onDate\">" + contents + "</a></td></tr>";
    }

    private static String page(int year, String rows) {
        return "<input id=\"year\" value=\"" + year + "\"/><div class=\"sche-comt\"><table>" + rows + "</table></div>";
    }
}
