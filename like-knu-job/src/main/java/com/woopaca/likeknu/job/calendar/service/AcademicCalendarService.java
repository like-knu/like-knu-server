package com.woopaca.likeknu.job.calendar.service;

import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.job.calendar.dto.AcademicCalendarMessage;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service("jobAcademicCalendarService")
@RequiredArgsConstructor
public class AcademicCalendarService {

    private final AcademicCalendarRepository academicCalendarRepository;

    /**
     * 새 일정을 저장하고, 학교에서 내리거나 날짜를 바꿔 더는 없는 일정은 지운다.
     *
     * @param completeMonths 일정을 빠짐없이 수집한 달. 이 달에 걸친 일정만 지운다
     */
    public void updateCalendars(List<AcademicCalendarMessage> calendarMessages, Set<YearMonth> completeMonths) {
        if (calendarMessages.isEmpty()) {
            return;
        }

        Set<AcademicCalendarMessage> savedCalendars = findSavedCalendars(calendarMessages);
        long failedCount = calendarMessages.stream()
                .distinct()
                .filter(calendarMessage -> !savedCalendars.contains(calendarMessage))
                .filter(calendarMessage -> !appendCalendar(calendarMessage))
                .count();
        // 바뀐 일정을 저장하지 못한 채 예전 일정을 지우면 일정이 사라지므로, 다음 수집 때 다시 정리한다.
        if (failedCount == 0) {
            removeMissingCalendars(Set.copyOf(calendarMessages), completeMonths);
        }
    }

    private void removeMissingCalendars(Set<AcademicCalendarMessage> collected, Set<YearMonth> completeMonths) {
        List<AcademicCalendar> missing = completeMonths.stream()
                .flatMap(month -> academicCalendarRepository.findOverlapping(month.atDay(1), month.atEndOfMonth())
                        .stream())
                .distinct()
                .filter(calendar -> !collected.contains(AcademicCalendarMessage.from(calendar)))
                .toList();
        if (missing.isEmpty()) {
            return;
        }

        missing.forEach(calendar -> log.info("학교 학사일정에 없는 일정 삭제. startDate = {}, endDate = {}, contents = {}",
                calendar.getStartDate(), calendar.getEndDate(), calendar.getContents()));
        academicCalendarRepository.deleteAll(missing);
    }

    private Set<AcademicCalendarMessage> findSavedCalendars(List<AcademicCalendarMessage> calendarMessages) {
        List<LocalDate> startDates = calendarMessages.stream()
                .map(AcademicCalendarMessage::getStartDate)
                .sorted()
                .toList();
        return academicCalendarRepository.findByStartDateBetween(startDates.get(0), startDates.get(startDates.size() - 1))
                .stream()
                .map(AcademicCalendarMessage::from)
                .collect(Collectors.toSet());
    }

    private boolean appendCalendar(AcademicCalendarMessage calendarMessage) {
        try {
            academicCalendarRepository.save(calendarMessage.toEntity());
            return true;
        } catch (DataAccessException e) {
            log.error("학사일정 저장 실패. startDate = {}, endDate = {}, contents = {}",
                    calendarMessage.getStartDate(), calendarMessage.getEndDate(), calendarMessage.getContents(), e);
            return false;
        }
    }
}
