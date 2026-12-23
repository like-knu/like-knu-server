package com.woopaca.likeknu.service.schedulealarm;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.ScheduleAlarmRule;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.ScheduleAlarmRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 알림을 보낼 학사일정을 schedule_alarm_rule로 고른다.
 */
@Component
@RequiredArgsConstructor
public class ScheduleAlarmCalendarFinder {

    private final AcademicCalendarRepository academicCalendarRepository;
    private final ScheduleAlarmRuleRepository scheduleAlarmRuleRepository;

    List<AcademicCalendar> find(ScheduleAlarmTiming timing, LocalDate today) {
        List<ScheduleAlarmRule> rules = scheduleAlarmRuleRepository.findAllByActiveTrueOrderById();
        return switch (timing) {
            case THREE_DAYS_BEFORE -> select(academicCalendarRepository.findAllByStartDate(today.plusDays(3)), rules);
            case DAY_BEFORE -> select(academicCalendarRepository.findAllByStartDate(today.plusDays(1)), rules);
            case START_DAY -> select(academicCalendarRepository.findAllByStartDate(today), rules);
            // 하루짜리 일정은 시작일 알림과 겹치므로 제외한다.
            case LAST_DAY -> select(academicCalendarRepository.findAllByEndDate(today)
                    .stream()
                    .filter(calendar -> calendar.getStartDate().isBefore(today))
                    .toList(), rules.stream()
                    .filter(ScheduleAlarmRule::isDeadline)
                    .toList());
        };
    }

    /**
     * 앞으로 알릴 일정을 시작일이 이른 순으로 조회한다. 진행 중인 일정도 포함한다.
     */
    List<AcademicCalendar> findUpcoming(LocalDate today, int limit) {
        return select(academicCalendarRepository.findAllByEndDateGreaterThanEqual(today),
                scheduleAlarmRuleRepository.findAllByActiveTrueOrderById())
                .stream()
                .sorted(Comparator.comparing(AcademicCalendar::getStartDate))
                .limit(limit)
                .toList();
    }

    /**
     * 규칙에 맞는 일정만 고른다. 학교에서 표기만 바꿔 다시 올린 일정이 함께 저장되어 있을 수 있어,
     * 기간이 같고 띄어쓰기나 기호만 다르면 하나로 본다. 예) 2027.1학기 등록, 2027. 1학기 등록기간
     */
    private List<AcademicCalendar> select(List<AcademicCalendar> calendars, List<ScheduleAlarmRule> rules) {
        Map<CalendarKey, AcademicCalendar> selected = new LinkedHashMap<>();
        calendars.stream()
                .sorted(Comparator.comparing(AcademicCalendar::getEndDate)
                        .thenComparing(calendar -> calendar.getContents().length(), Comparator.reverseOrder())
                        .thenComparing(AcademicCalendar::getContents))
                .filter(calendar -> rules.stream().anyMatch(rule -> rule.matches(calendar)))
                .forEach(calendar -> selected.putIfAbsent(CalendarKey.of(calendar), calendar));
        return List.copyOf(selected.values());
    }

    private record CalendarKey(String name, LocalDate startDate, LocalDate endDate) {

        static CalendarKey of(AcademicCalendar calendar) {
            // 가운뎃점으로 쓰이는 ㆍ(아래아)는 글자로 분류되어 따로 뺀다.
            String name = ScheduleAlarmMessage.nameOf(calendar).replaceAll("[^\\p{L}\\p{N}]|ㆍ", "");
            return new CalendarKey(name, calendar.getStartDate(), calendar.getEndDate());
        }
    }
}
