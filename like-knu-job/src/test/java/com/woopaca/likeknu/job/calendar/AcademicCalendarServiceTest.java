package com.woopaca.likeknu.job.calendar;

import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.job.calendar.dto.AcademicCalendarMessage;
import com.woopaca.likeknu.job.calendar.service.AcademicCalendarService;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AcademicCalendarServiceTest {

    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

    private final AcademicCalendarRepository repository = mock(AcademicCalendarRepository.class);
    private final AcademicCalendarService service = new AcademicCalendarService(repository);

    private final AcademicCalendarMessage saved = calendar(LocalDate.of(2026, 12, 14), "기말고사");
    private final AcademicCalendarMessage added = calendar(LocalDate.of(2026, 12, 22), "동계방학");

    @BeforeEach
    void setUp() {
        when(repository.findByStartDateBetween(any(), any())).thenReturn(List.of(saved.toEntity()));
    }

    @Test
    @DisplayName("DB에 없는 일정만 저장하고, 여러 달에 걸쳐 중복 수집된 일정은 한 번만 저장한다")
    void appendOnlyNewCalendars() {
        service.updateCalendars(List.of(saved, added, calendar(LocalDate.of(2026, 12, 22), "동계방학")), Set.of());

        verify(repository, times(1)).save(contents("동계방학"));
        verify(repository, never()).save(contents("기말고사"));
    }

    @Test
    @DisplayName("일부 일정의 저장에 실패해도 나머지 일정은 저장한다")
    void isolateSaveFailure() {
        when(repository.save(contents("동계방학"))).thenThrow(new DataIntegrityViolationException("저장 실패"));

        service.updateCalendars(List.of(added, calendar(LocalDate.of(2027, 3, 2), "개강")),
                Set.of(DECEMBER));

        verify(repository).save(contents("개강"));
        verify(repository, never()).deleteAll(anyIterable());
    }

    @Test
    @DisplayName("날짜가 바뀐 일정은 새로 저장하고 예전 일정을 지운다")
    void removeRescheduledCalendar() {
        AcademicCalendar previous = saved.toEntity();
        when(repository.findOverlapping(DECEMBER.atDay(1), DECEMBER.atEndOfMonth())).thenReturn(List.of(previous));

        service.updateCalendars(List.of(calendar(LocalDate.of(2026, 12, 15), "기말고사")), Set.of(DECEMBER));

        verify(repository).save(contents("기말고사"));
        verify(repository).deleteAll(List.of(previous));
    }

    @Test
    @DisplayName("빠짐없이 수집하지 못한 달의 일정과 그대로인 일정은 지우지 않는다")
    void keepCalendars() {
        when(repository.findOverlapping(DECEMBER.atDay(1), DECEMBER.atEndOfMonth()))
                .thenReturn(List.of(saved.toEntity()));

        service.updateCalendars(List.of(added), Set.of());
        service.updateCalendars(List.of(saved, added), Set.of(DECEMBER));

        verify(repository, never()).deleteAll(anyIterable());
    }

    private static AcademicCalendar contents(String contents) {
        return argThat(calendar -> calendar != null && calendar.getContents().equals(contents));
    }

    private static AcademicCalendarMessage calendar(LocalDate date, String contents) {
        return AcademicCalendarMessage.builder().startDate(date).endDate(date).contents(contents).build();
    }
}
