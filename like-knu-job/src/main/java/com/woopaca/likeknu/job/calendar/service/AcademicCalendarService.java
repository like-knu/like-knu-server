package com.woopaca.likeknu.job.calendar.service;

import com.woopaca.likeknu.job.calendar.dto.AcademicCalendarMessage;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service("jobAcademicCalendarService")
@RequiredArgsConstructor
public class AcademicCalendarService {

    private final AcademicCalendarRepository academicCalendarRepository;

    public void updateCalendars(List<AcademicCalendarMessage> calendarMessages) {
        if (calendarMessages.isEmpty()) {
            return;
        }

        Set<AcademicCalendarMessage> savedCalendars = findSavedCalendars(calendarMessages);
        calendarMessages.stream()
                .distinct()
                .filter(calendarMessage -> !savedCalendars.contains(calendarMessage))
                .forEach(this::appendCalendar);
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

    private void appendCalendar(AcademicCalendarMessage calendarMessage) {
        try {
            academicCalendarRepository.save(calendarMessage.toEntity());
        } catch (DataAccessException e) {
            log.error("학사일정 저장 실패. startDate = {}, endDate = {}, contents = {}",
                    calendarMessage.getStartDate(), calendarMessage.getEndDate(), calendarMessage.getContents(), e);
        }
    }
}
