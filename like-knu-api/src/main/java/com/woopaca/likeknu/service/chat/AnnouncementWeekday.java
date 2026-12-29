package com.woopaca.likeknu.service.chat;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 공지 본문에서 "2026. 1. 4.(월)"처럼 날짜와 요일이 맞지 않는 곳을 찾는다. 연도와 요일 중 무엇이 틀렸는지는
 * 알 수 없어 고치지 않고, 다음 해로 보면 요일이 맞을 때만 함께 알려 준다.
 */
final class AnnouncementWeekday {

    private static final int MAX_MISMATCHES = 3;
    private static final Pattern DATE = Pattern.compile(
            "(?<![\\d.])(?:(20\\d{2}|'?\\d{2})\\s*[년.\\-/]\\s*)?(\\d{1,2})\\s*[월.\\-/]\\s*(\\d{1,2})\\s*[일.]?"
                    + "\\s*\\(\\s*([월화수목금토일])(?:요일)?\\s*\\)");

    private AnnouncementWeekday() {
    }

    /** @param postedDate 연도가 없는 날짜는 게시일에 가장 가까운 해로 본다. */
    static List<String> findMismatches(String content, LocalDate postedDate) {
        return DATE.matcher(content)
                .results()
                .map(match -> describeMismatch(match, postedDate))
                .filter(Objects::nonNull)
                .distinct()
                .limit(MAX_MISMATCHES)
                .toList();
    }

    private static String describeMismatch(MatchResult match, LocalDate postedDate) {
        try {
            LocalDate date = toDate(match.group(1), match.group(2), match.group(3), postedDate);
            String actual = nameWeekday(date);
            if (actual.equals(match.group(4))) {
                return null;
            }
            // 연말에 다음 해의 날짜를 올해로 잘못 적는 일이 많다.
            LocalDate nextYear = date.plusYears(1);
            boolean isNextYear = date.isBefore(postedDate) && nameWeekday(nextYear).equals(match.group(4));
            return "'" + match.group().strip() + "'(" + date + "은 실제로 " + actual + "요일"
                    + (isNextYear ? ", " + nextYear + "이면 요일이 맞음)" : ")");
        } catch (DateTimeException exception) {
            return null;
        }
    }

    private static String nameWeekday(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN);
    }

    /** @param writtenYear 적혀 있지 않으면 null. 이때는 postedDate에 가장 가까운 해로 본다. */
    static LocalDate toDate(String writtenYear, String writtenMonth, String writtenDay, LocalDate postedDate) {
        int month = Integer.parseInt(writtenMonth);
        int day = Integer.parseInt(writtenDay);
        if (writtenYear != null) {
            int year = Integer.parseInt(writtenYear.replace("'", ""));
            return LocalDate.of(year < 100 ? 2000 + year : year, month, day);
        }
        return Stream.of(-1, 0, 1)
                .map(offset -> LocalDate.of(postedDate.getYear() + offset, month, 1))
                .min(Comparator.comparingLong(date -> Math.abs(ChronoUnit.DAYS.between(postedDate, date))))
                .orElseThrow()
                .withDayOfMonth(day);
    }
}
