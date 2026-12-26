package com.woopaca.likeknu.service.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * 공지 본문에서 신청 기간이나 마감이 적힌 줄을 찾는다. 표기가 제각각이라 날짜로 바꾸지 않고 적힌 그대로 AI에 준다.
 */
final class AnnouncementPeriod {

    static final String UNKNOWN = "본문에서 기간을 확인하지 못함";
    static final String OTHER_DATE = "신청 기간인지 알 수 없는 날짜: ";
    static final String OMITTED = "신청 기간이 더 있지만 생략함. 본문을 읽어 확인해야 함";

    private static final int MAX_LINES = 4;
    private static final int MAX_LINE_LENGTH = 150;
    /** 이보다 길면 제목이 아니라 문장으로 본다. 아래에 적힌 날짜가 공고일일 수 있다. */
    private static final int MAX_TITLE_LENGTH = 60;
    /** 긴 줄에서 날짜 앞에 남길 길이. "접수기간" 같은 말은 대개 날짜 바로 앞에 있다. */
    private static final int LENGTH_BEFORE_DATE = 60;

    private static final Pattern APPLICATION = Pattern.compile(
            "신청|접수|모집|응모|제출|마감|(선발|채용|소진|충원)\\s*시\\s*까지");
    /** 근로 기간이나 행사 일정처럼 신청 기간이 아닌 날짜에 붙는 말 */
    private static final Pattern OTHER_LABEL = Pattern.compile("기간|기한|일시|일정|발표|게시|면접|시상|교육|행사|결과");
    private static final Pattern DATE = Pattern.compile(
            "(?<!\\d)(0?[1-9]|1[0-2])\\s*[./월]\\s*(0?[1-9]|[12]\\d|3[01])(?!\\d)|\\d{4}-\\d{1,2}-\\d{1,2}"
                    // 월 없이 "28일까지", "~ 29일 16시 30분까지"처럼 적기도 한다. "30일간"이나 "1일 8시간"은 날짜가 아니다.
                    + "|(?<!\\d)(0?[1-9]|[12]\\d|3[01])일\\s*(\\([월화수목금토일]\\))?\\s*(오전|오후)?"
                    + "\\s*(\\d{1,2}\\s*(시(\\s*\\d{1,2}\\s*분)?|:\\s*\\d{2}))?\\s*까지|(오늘|금일|내일)\\s*까지"
                    + "|(선발|채용|소진|마감|충원)\\s*시\\s*까지|상시|수시\\s*모집(?!\\s*(합격|전형|요강|등록))");
    /** "평점 3.5 이상", "3.5/4.5", "2.5배수"처럼 날짜와 모양이 같은 수 */
    private static final Pattern DECIMAL = Pattern.compile(
            "[0-4]\\.\\d+\\s*/\\s*4\\.[35]|(평점|학점|성적)\\s*(평균)?\\s*[이은:]?\\s*\\d\\.\\d+(\\s*/\\s*\\d\\.\\d+)?"
                    + "|\\d+\\.\\d+\\s*(이상|이하|미만|초과|점(?!심)|배|만|억|%)");

    private AnnouncementPeriod() {
    }

    /**
     * @return 신청 기간이 적힌 줄. 없으면 확인하지 못했다는 말과, 있다면 다른 날짜를 구분해서 돌려준다.
     */
    static List<String> findLines(String content) {
        List<String> applications = new ArrayList<>();
        List<String> others = new ArrayList<>();
        // 날짜 없이 "신청기간"만 적힌 줄. 표처럼 아래로 날짜가 이어지는 동안 유지한다.
        String title = null;
        for (String line : content.split("\n")) {
            List<Integer> dates = findDates(line);
            if (dates.isEmpty()) {
                title = line.length() <= MAX_TITLE_LENGTH && hasLabel(line) ? line : null;
                continue;
            }
            String excerpt = cutAroundDate(line, dates);
            if (hasLabel(excerpt)) {
                (isApplication(excerpt) ? applications : others).add(excerpt);
            } else if (title != null) {
                (isApplication(title) ? applications : others).add(title + " " + excerpt);
            } else if (excerpt.contains("까지")) {
                others.add(excerpt);
            }
        }
        return describe(applications, others);
    }

    private static List<String> describe(List<String> applications, List<String> others) {
        List<String> lines = new ArrayList<>();
        if (applications.isEmpty()) {
            lines.add(UNKNOWN);
            others.stream().limit(MAX_LINES).map(OTHER_DATE::concat).forEach(lines::add);
            return lines;
        }
        applications.stream().limit(MAX_LINES).forEach(lines::add);
        if (applications.size() > MAX_LINES) {
            lines.add(OMITTED);
        }
        return lines;
    }

    private static List<Integer> findDates(String line) {
        String withoutDecimals = DECIMAL.matcher(line).replaceAll(decimal -> " ".repeat(decimal.group().length()));
        return DATE.matcher(withoutDecimals)
                .results()
                .map(MatchResult::start)
                .toList();
    }

    /** 긴 줄은 날짜가 남도록 자른다. 날짜가 여럿이면 신청이나 마감과 함께 적힌 날짜를 고른다. */
    private static String cutAroundDate(String line, List<Integer> dates) {
        return dates.stream()
                .map(date -> cut(line, date - LENGTH_BEFORE_DATE))
                .filter(AnnouncementPeriod::isApplication)
                .findFirst()
                .orElseGet(() -> cut(line, dates.get(0) - LENGTH_BEFORE_DATE));
    }

    private static String cut(String line, int from) {
        if (line.length() <= MAX_LINE_LENGTH) {
            return line;
        }
        int start = Math.max(0, from);
        int end = Math.min(line.length(), start + MAX_LINE_LENGTH);
        return (start > 0 ? "…" : "") + line.substring(start, end) + (end < line.length() ? "…" : "");
    }

    private static boolean hasLabel(String text) {
        return isApplication(text) || OTHER_LABEL.matcher(text).find();
    }

    private static boolean isApplication(String text) {
        return APPLICATION.matcher(text).find();
    }
}
