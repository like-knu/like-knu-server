package com.woopaca.likeknu.collector.announcement.attachment;

import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 엑셀에 숫자로 저장된 날짜와 금액을 화면에 보이는 대로 적는다.
 */
final class SheetNumber {

    /** 표시 형식의 조각. 따옴표나 역슬래시 뒤의 글자는 그대로 보이는 글자다. */
    private static final Pattern TOKEN = Pattern.compile(
            "\"([^\"]*)\"|\\\\(.)|[_*].|\\[[^]]*]|(?i:(AM/PM|A/P|a{3,4}|y+|m+|d+|h+|s+))|(.)", Pattern.DOTALL);
    private static final Pattern ELAPSED = Pattern.compile("(?i)\\[[hms]+]");

    private SheetNumber() {
    }

    static String format(double value, int index, String format, boolean is1904) {
        String pattern = toPattern(index, format);
        return toDatePattern(pattern)
                .filter(date -> DateUtil.isValidExcelDate(value))
                .map(date -> DateTimeFormatter.ofPattern(date, Locale.KOREA)
                        .format(DateUtil.getLocalDateTime(value, is1904, true)))
                .orElseGet(() -> new DataFormatter(Locale.KOREA)
                        .formatRawCellContents(value, index, pattern, is1904));
    }

    /** 한국어 엑셀은 형식 번호만 적힌 날짜를 연도부터 보여 준다. */
    private static String toPattern(int index, String format) {
        if (index == 32 || index == 33) {
            return "h\"시\" mm\"분\"";
        }
        if (index == 14 || index >= 27 && index <= 36 || index >= 50 && index <= 58) {
            return "yyyy-mm-dd";
        }
        String pattern = format != null ? format : BuiltinFormats.getBuiltinFormat(index);
        return pattern == null ? "General" : pattern;
    }

    /**
     * POI는 '월', '일'이나 괄호가 들어간 형식을 날짜로 알아보지 못해 직접 바꾼다.
     *
     * @return 자바의 날짜 형식. 날짜가 아니면 비어 있다.
     */
    private static Optional<String> toDatePattern(String format) {
        if (ELAPSED.matcher(format).find()) {
            return Optional.empty();
        }
        List<String> tokens = new ArrayList<>();
        List<Boolean> literals = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(format);
        while (matcher.find()) {
            String other = matcher.group(4);
            if (";".equals(other)) {
                break;
            }
            if (other != null && "0#?@GE".contains(other.toUpperCase(Locale.ROOT))) {
                return Optional.empty();
            }
            String literal = matcher.group(1) != null ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : other;
            if (literal != null && !literal.isEmpty() || matcher.group(3) != null) {
                tokens.add(literal != null ? literal : matcher.group(3).toLowerCase(Locale.ROOT));
                literals.add(literal != null);
            }
        }
        if (!literals.contains(false)) {
            return Optional.empty();
        }
        boolean isHalfDay = tokens.contains("am/pm") || tokens.contains("a/p");
        StringBuilder pattern = new StringBuilder();
        char previous = ' ';
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (literals.get(i)) {
                // 따옴표를 글자마다 여닫으면 붙은 따옴표가 글자로 읽히므로 이어진 글자는 함께 묶는다.
                pattern.append(i > 0 && literals.get(i - 1) ? "" : "'")
                        .append(token.replace("'", "''"))
                        .append(i + 1 < literals.size() && literals.get(i + 1) ? "" : "'");
                continue;
            }
            pattern.append(switch (token.charAt(0)) {
                case 'y' -> token.length() > 2 ? "yyyy" : "yy";
                case 'm' -> previous == 'h' || isBeforeSecond(tokens, literals, i)
                        ? "m".repeat(Math.min(token.length(), 2)) : "M".repeat(Math.min(token.length(), 4));
                case 'd' -> token.length() > 3 ? "EEEE" : token.length() == 3 ? "E" : token;
                case 'h' -> (isHalfDay ? "h" : "H").repeat(Math.min(token.length(), 2));
                case 's' -> "s".repeat(Math.min(token.length(), 2));
                // aaa와 aaaa는 한국어 요일, am/pm과 a/p는 오전과 오후다.
                default -> token.startsWith("aaa") ? token.length() > 3 ? "EEEE" : "E" : "a";
            });
            previous = token.charAt(0);
        }
        return Optional.of(pattern.toString());
    }

    /** m은 시 뒤나 초 앞에 있으면 분이고, 아니면 월이다. */
    private static boolean isBeforeSecond(List<String> tokens, List<Boolean> literals, int index) {
        for (int i = index + 1; i < tokens.size(); i++) {
            if (!literals.get(i)) {
                return tokens.get(i).startsWith("s");
            }
        }
        return false;
    }
}
