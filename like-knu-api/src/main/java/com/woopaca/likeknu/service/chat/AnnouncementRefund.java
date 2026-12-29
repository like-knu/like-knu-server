package com.woopaca.likeknu.service.chat;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 환불 공지의 신청일별 환불액 표 아래에, 오늘이 어느 줄인지와 신청을 받는 기간을 적는다. AI에 맡기면 표에 없는 날의
 * 환불액을 지어내거나, 환불액이 정해지는 날짜를 신청 기간으로 잘못 말하는 일이 있다.
 */
final class AnnouncementRefund {

    static final String MARK = "[앱이 확인한 내용]";

    /** 첨부파일에서 표의 제목과 신청 기간을 찾아볼 줄 수 */
    private static final int MAX_LINES_BEFORE = 8;
    private static final String DATE = "(?:'?(20\\d{2}|\\d{2})\\s*\\.\\s*)?(\\d{1,2})\\s*\\.\\s*(\\d{1,2})\\s*\\.?"
            + "\\s*(?:\\([월화수목금토일]\\))?";
    private static final Pattern RANGE = Pattern.compile(DATE + "\\s*[~∼～]\\s*(?:" + DATE + ")?");
    private static final Pattern AMOUNT = Pattern.compile("전액|분의|없음|불가|\\d\\s*%");
    private static final Pattern APPLICATION_PERIOD = Pattern.compile("신청\\s*기간\\s*:\\s*(.*\\d.*)");
    /** "기간 내 미신청 시 환불 불가(기한엄수), 환불 신청 과목 수강신청은 취소됨"처럼 다른 경우를 한 줄에 적은 문장 */
    private static final Pattern TWO_CASES = Pattern.compile(
            "(?m)^(.*미신청\\s*시.*불가(?:\\([^)]*\\))?)\\s*,\\s*(환불\\s*신청.*취소.*)$");

    private AnnouncementRefund() {
    }

    /** @return 환불액 표가 없으면 받은 본문 그대로 */
    static String describe(String content, LocalDate postedDate, LocalDate today) {
        if (content == null || !content.contains("환불")) {
            return content;
        }
        List<String> lines = new ArrayList<>(List.of(content.split("\n", -1)));
        List<Row> rows = new ArrayList<>();
        int last = -1;
        for (int index = 0; index < lines.size(); index++) {
            Row row = toRow(lines.get(index), postedDate);
            if (row != null) {
                rows.add(row);
                last = index;
            } else if (!rows.isEmpty()) {
                break;
            }
        }
        if (rows.size() < 2) {
            return content;
        }
        lines.add(last + 1, summarize(rows, today, content));
        return TWO_CASES.matcher(String.join("\n", lines)).replaceAll(
                "$1\n※ $2 (환불을 신청했을 때의 일이다. 신청하지 않았을 때 취소된다는 뜻이 아니다)");
    }

    /**
     * 첨부파일에는 여러 안내와 표가 함께 있어, 바로 위에서 환불을 말한 표에만 설명을 붙인다.
     *
     * @return 환불액 표가 없으면 받은 글자 그대로
     */
    static String describeAttachment(String content, LocalDate postedDate, LocalDate today) {
        if (content == null || !content.contains("환불")) {
            return content;
        }
        List<String> lines = List.of(content.split("\n", -1));
        List<String> described = new ArrayList<>();
        int previousEnd = 0;
        for (int index = 0; index < lines.size(); ) {
            int start = index;
            List<Row> rows = new ArrayList<>();
            for (Row row = toRow(lines.get(index), postedDate); row != null;
                 row = index < lines.size() ? toRow(lines.get(index), postedDate) : null) {
                rows.add(row);
                index++;
            }
            if (rows.isEmpty()) {
                described.add(lines.get(index++));
                continue;
            }
            described.addAll(lines.subList(start, index));
            String before = String.join("\n", lines.subList(Math.max(previousEnd, start - MAX_LINES_BEFORE), start));
            if (rows.size() > 1 && before.contains("환불")) {
                described.add(summarize(rows, today, before));
            }
            previousEnd = index;
        }
        return String.join("\n", described);
    }

    private static String summarize(List<Row> rows, LocalDate today, String content) {
        return MARK + " " + describeToday(rows, today) + describeMissingDays(rows) + describePeriod(content);
    }

    private static String describeToday(List<Row> rows, LocalDate today) {
        String date = ChatTools.formatDate(today);
        return rows.stream()
                .filter(row -> row.contains(today))
                .findFirst()
                .map(row -> "오늘 " + date + "에 신청했을 때의 환불액은 '" + row.amount() + "'이다.")
                .orElseGet(() -> "오늘 " + date + "은 위 표의 어느 줄에도 없다. 오늘 신청하면 얼마를 돌려받는지는 이 공지로 알 수 없다. "
                        + "앞뒤 줄의 비율이나 '얼마에서 얼마 사이'로 추측하지 말고, 오늘은 표에 없는 날이라고 말한 뒤 "
                        + "문의처에 확인하라고 안내한다.");
    }

    /** 오늘이 표에 없다는 말을 표에 있는 다른 날에도 적용하지 않도록, 빠진 날이 언제인지 적는다. */
    private static String describeMissingDays(List<Row> rows) {
        List<String> missing = new ArrayList<>();
        for (int index = 1; index < rows.size(); index++) {
            LocalDate end = rows.get(index - 1).end();
            LocalDate next = rows.get(index).start();
            if (end == null || !next.isAfter(end)) {
                return "";
            }
            LocalDate first = end.plusDays(1);
            LocalDate last = next.minusDays(1);
            if (first.equals(last)) {
                missing.add(ChatTools.formatDate(first));
            } else if (first.isBefore(last)) {
                missing.add(ChatTools.formatDate(first) + "부터 " + ChatTools.formatDate(last) + "까지");
            }
        }
        return (missing.isEmpty() ? " 위 표의 줄 사이에 빠진 날은 없다."
                : " 위 표의 줄 사이에 빠진 날은 " + String.join(", ", missing) + "뿐이다.")
                + " 다른 날의 환불액은 그 날짜가 들어 있는 줄을 따른다.";
    }

    private static String describePeriod(String content) {
        Matcher period = APPLICATION_PERIOD.matcher(content);
        return " 위 표의 날짜는 환불액이 정해지는 신청일이며 신청 기간이 아니다."
                + (period.find() ? " 신청 기간은 '" + period.group(1).strip()
                + "'이다. 신청 기간을 말할 때는 시작일이나 마감일을 빼거나 바꾸지 않고 이대로 적는다." : "");
    }

    private static Row toRow(String line, LocalDate postedDate) {
        String[] cells = line.split("\\|");
        if (cells.length < 2 || !AMOUNT.matcher(cells[cells.length - 1]).find()) {
            return null;
        }
        Matcher range = RANGE.matcher(line);
        if (!range.find()) {
            return null;
        }
        try {
            LocalDate start = AnnouncementWeekday.toDate(range.group(1), range.group(2), range.group(3), postedDate);
            LocalDate end = range.group(5) == null ? null
                    : AnnouncementWeekday.toDate(range.group(4), range.group(5), range.group(6), start);
            return new Row(start, end, cells[cells.length - 1].strip());
        } catch (DateTimeException exception) {
            return null;
        }
    }

    /** @param end 끝나는 날이 적혀 있지 않으면 null */
    private record Row(LocalDate start, LocalDate end, String amount) {

        boolean contains(LocalDate date) {
            return !date.isBefore(start) && (end == null || !date.isAfter(end));
        }
    }
}
