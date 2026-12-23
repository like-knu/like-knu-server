package com.woopaca.likeknu.service.schedulealarm;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.entity.AcademicCalendar;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * 학사일정 알림의 제목과 본문을 만든다.
 */
record ScheduleAlarmMessage(String title, String body) {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M월 d일(E)", Locale.KOREAN);
    private static final int MAX_LISTED = 3;
    /** notification.notification_body 컬럼의 길이 */
    private static final int MAX_BODY_LENGTH = 150;

    static ScheduleAlarmMessage of(ScheduleAlarmTiming timing, List<AcademicCalendar> calendars) {
        AcademicCalendar first = calendars.get(0);
        if (calendars.size() == 1) {
            return new ScheduleAlarmMessage(singleTitle(timing, first),
                    periodOf(first) + "\n자세한 내용은 학교 공지에서 확인해 주세요.");
        }

        String name = String.format("%s 외 %d개 일정", nameOf(first), calendars.size() - 1);
        String title = timing == ScheduleAlarmTiming.LAST_DAY
                ? String.format("오늘은 %s의 마지막 날이에요", name)
                : String.format("%s %s이 시작돼요", whenOf(timing), name);
        return new ScheduleAlarmMessage(title, listOf(calendars));
    }

    /**
     * 일정을 한 줄에 하나씩 나열한다. 길이를 넘으면 중간에서 자르지 않고 들어가는 일정까지만 넣는다.
     */
    private static String listOf(List<AcademicCalendar> calendars) {
        StringJoiner body = new StringJoiner("\n");
        for (AcademicCalendar calendar : calendars.subList(0, Math.min(calendars.size(), MAX_LISTED))) {
            String line = String.format("%s %s", nameOf(calendar), periodOf(calendar));
            if (body.length() + 1 + line.length() > MAX_BODY_LENGTH) {
                break;
            }
            body.add(line);
        }
        return body.toString();
    }

    private static String singleTitle(ScheduleAlarmTiming timing, AcademicCalendar calendar) {
        String name = nameOf(calendar);
        if (timing == ScheduleAlarmTiming.LAST_DAY) {
            return String.format("오늘은 %s 마지막 날이에요", name);
        }
        if (calendar.getStartDate().equals(calendar.getEndDate())) {
            return String.format("%s %s 일정이 있어요", whenOf(timing), name);
        }
        return String.format("%s부터 %s 기간이에요", whenOf(timing), name);
    }

    private static String whenOf(ScheduleAlarmTiming timing) {
        return switch (timing) {
            case THREE_DAYS_BEFORE -> "3일 뒤";
            case DAY_BEFORE -> "내일";
            case START_DAY, LAST_DAY -> "오늘";
        };
    }

    /**
     * 문장에 넣기 좋게 앞의 연도와 뒤의 '기간'을 뗀다. 예) 2027. 1학기 수강신청기간 → 1학기 수강신청
     */
    static String nameOf(AcademicCalendar calendar) {
        return calendar.getContents()
                .strip()
                .replaceFirst("^\\d{4}\\.\\s*", "")
                .replaceFirst("\\s*기간$", "");
    }

    private static String periodOf(AcademicCalendar calendar) {
        LocalDate start = calendar.getStartDate();
        LocalDate end = calendar.getEndDate();
        return start.equals(end) ? DATE.format(start) : DATE.format(start) + " ~ " + DATE.format(end);
    }
}
