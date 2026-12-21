package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.schedule.MonthlyScheduleResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleListDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ScheduleService {

    private final AcademicCalendarRepository academicCalendarRepository;

    public List<ScheduleResponse> getScheduleResponses() {
        LocalDate startDate = LocalDate.now().withDayOfMonth(1).minusMonths(1);
        LocalDate endDate = startDate.plusMonths(7);
        endDate = endDate.withDayOfMonth(endDate.lengthOfMonth());

        List<ScheduleResponse> responses = new ArrayList<>();
        if (startDate.getYear() == endDate.getYear()) {
            responses.addAll(fetchScheduleResponses(startDate, endDate));
        } else {
            responses.addAll(fetchScheduleResponses(startDate, LocalDate.of(startDate.getYear(), 12, 31)));
            responses.addAll(fetchScheduleResponses(LocalDate.of(endDate.getYear(), 1, 1), endDate));
        }

        return responses;
    }

    public MonthlyScheduleResponse getMonthlySchedules(YearMonth yearMonth) {
        List<ScheduleDto> schedules = academicCalendarRepository
                .findOverlapping(yearMonth.atDay(1), yearMonth.atEndOfMonth())
                .stream()
                .map(ScheduleDto::from)
                .toList();

        YearMonth firstYearMonth = academicCalendarRepository.findFirstStartDate()
                .map(YearMonth::from)
                .orElse(null);
        YearMonth lastYearMonth = academicCalendarRepository.findLastEndDate()
                .map(YearMonth::from)
                .orElse(null);

        return new MonthlyScheduleResponse(yearMonth, schedules, firstYearMonth, lastYearMonth);
    }

    /**
     * 내용으로 학사일정을 검색한다. 다가오는 일정은 가까운 순, 지난 일정은 최근 순으로 나눠 반환한다.
     *
     * @param today 오늘 날짜. 이날 끝나는 일정은 다가오는 일정에 포함한다
     */
    public ScheduleSearchResponse searchSchedules(String keyword, LocalDate today) {
        Map<Boolean, List<AcademicCalendar>> partitioned = academicCalendarRepository
                .findByContentsContaining(keyword)
                .stream()
                .collect(Collectors.partitioningBy(calendar -> !calendar.getEndDate().isBefore(today)));

        List<ScheduleDto> upcoming = partitioned.get(true)
                .stream()
                .sorted(Comparator.comparing(AcademicCalendar::getStartDate)
                        .thenComparing(AcademicCalendar::getEndDate, Comparator.reverseOrder()))
                .map(ScheduleDto::from)
                .toList();
        List<ScheduleDto> past = partitioned.get(false)
                .stream()
                .sorted(Comparator.comparing(AcademicCalendar::getEndDate, Comparator.reverseOrder())
                        .thenComparing(AcademicCalendar::getStartDate, Comparator.reverseOrder()))
                .map(ScheduleDto::from)
                .toList();

        return new ScheduleSearchResponse(keyword, upcoming, past);
    }

    private List<ScheduleResponse> fetchScheduleResponses(LocalDate startDate, LocalDate endDate) {
        Map<LocalDate, List<ScheduleListDto>> list = academicCalendarRepository.findByStartDateBetween(startDate, endDate)
                .stream()
                .sorted(Comparator.comparing(AcademicCalendar::getStartDate))
                .collect(Collectors.groupingBy(
                        academicCalendar -> academicCalendar.getStartDate().withDayOfMonth(1),
                        Collectors.mapping(ScheduleListDto::of, Collectors.toList())));

        List<ScheduleResponse> response = list.entrySet()
                .stream()
                .map(entry -> ScheduleResponse.of(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(ScheduleResponse::getLocalDate))
                .collect(Collectors.toList());

        response.stream()
                .findFirst()
                .ifPresent(ScheduleResponse::setScheduleCriterionWithYear);

        return response;
    }

}
