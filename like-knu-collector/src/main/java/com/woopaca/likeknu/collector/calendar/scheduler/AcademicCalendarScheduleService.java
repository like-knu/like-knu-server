package com.woopaca.likeknu.collector.calendar.scheduler;

import com.woopaca.likeknu.collector.calendar.AcademicCalendarPageParser;
import com.woopaca.likeknu.collector.calendar.AcademicCalendarRequestManager;
import com.woopaca.likeknu.collector.calendar.dto.AcademicCalendarDto;
import com.woopaca.likeknu.collector.calendar.dto.CalendarsMessage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class AcademicCalendarScheduleService {

    private static final String SEOUL = "Asia/Seoul";
    private static final int COLLECT_MONTHS = 12;

    private final ApplicationEventPublisher applicationEventPublisher;
    private final AcademicCalendarRequestManager academicCalendarRequestManager;
    private final AcademicCalendarPageParser academicCalendarPageParser;

    public AcademicCalendarScheduleService(ApplicationEventPublisher applicationEventPublisher, AcademicCalendarRequestManager academicCalendarRequestManager, AcademicCalendarPageParser academicCalendarPageParser) {
        this.applicationEventPublisher = applicationEventPublisher;
        this.academicCalendarRequestManager = academicCalendarRequestManager;
        this.academicCalendarPageParser = academicCalendarPageParser;
    }

    /**
     * 학사일정 알림(오전 8시, 9시, 오후 7시)에 바뀐 날짜가 반영되도록 매일 첫 알림 전에 수집한다.
     */
    @Scheduled(cron = "0 0 7 * * *", zone = SEOUL)
    public void schedulingAcademicCalendarProduce() {
        YearMonth currentMonth = YearMonth.now(ZoneId.of(SEOUL));
        List<AcademicCalendarDto> calendars = new ArrayList<>();
        Set<YearMonth> completeMonths = new HashSet<>();
        for (int offset = 0; offset < COLLECT_MONTHS; offset++) {
            YearMonth yearMonth = currentMonth.plusMonths(offset);
            List<AcademicCalendarDto> monthlyCalendars = collect(yearMonth);
            if (isComplete(monthlyCalendars, yearMonth)) {
                completeMonths.add(yearMonth);
            }
            monthlyCalendars.stream()
                    .filter(calendar -> StringUtils.hasText(calendar.contents()))
                    .forEach(calendars::add);
        }

        applicationEventPublisher.publishEvent(new CalendarsMessage(calendars, completeMonths));
    }

    private List<AcademicCalendarDto> collect(YearMonth yearMonth) {
        String pageSource = academicCalendarRequestManager
                .fetchAcademicCalendarPage(yearMonth.getYear(), yearMonth.getMonthValue());
        return academicCalendarPageParser.parseAcademicCalendarPage(pageSource, yearMonth.getMonthValue());
    }

    /**
     * 학교 페이지가 바뀌거나 잘못 응답했을 때 저장된 일정을 지우지 않도록, 결과가 온전해 보일 때만 완전하다고 본다.
     */
    private boolean isComplete(List<AcademicCalendarDto> calendars, YearMonth yearMonth) {
        return !calendars.isEmpty() && calendars.stream()
                .allMatch(calendar -> StringUtils.hasText(calendar.contents()) && calendar.overlaps(yearMonth));
    }
}
