package com.woopaca.likeknu.service.chat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 질문에 적힌 개인정보를 저장하거나 AI에 보내기 전에 가린다.
 */
public final class PersonalInfoMasker {

    static final String MASK = "(개인정보 가림)";

    private static final Pattern PERSONAL_INFO = Pattern.compile(String.join("|",
            // 이메일
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+",
            // 주민등록번호, 외국인등록번호
            "(?<!\\d)\\d{6}\\s?[-–]?\\s?[1-8]\\d{6}(?!\\d)",
            // 전화번호
            "(?<!\\d)(?:\\+?82[-.\\s]?0?|0)1[016789][-.\\s]?\\d{3,4}[-.\\s]?\\d{4}(?!\\d)",
            "(?<!\\d)0\\d{1,2}[-.\\s)]{1,2}\\d{3,4}[-.\\s]\\d{4}(?!\\d)",
            // 카드번호
            "(?<!\\d)\\d{4}[-\\s]\\d{4,6}[-\\s]\\d{4,5}(?:[-\\s]\\d{3,4})?(?!\\d)",
            // 여권번호
            "(?<![A-Za-z0-9])[A-Za-z]\\d{3}[A-Za-z0-9]\\d{4}(?![A-Za-z0-9])",
            // 날짜는 가리지 않는다. 뒤에 시각이나 다른 날짜가 이어져도 아래의 긴 번호로 보지 않게 먼저 찾는다.
            "(?<!\\d)(?<date>(?:19|20)\\d{2}(?:(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01])"
                    + "|\\s?[-./\\s]\\s?(?:0?[1-9]|1[0-2])\\s?[-./\\s]\\s?(?:0?[1-9]|[12]\\d|3[01])))(?!\\d)",
            // 계좌번호, 운전면허번호, 학번처럼 9자리가 넘는 번호
            "(?<!\\d)\\d(?:-?\\d){8,}",
            // 띄어쓰기나 점으로 나눠 적은 번호. "12.24 12.28 10:00"처럼 짧은 수만 이어지면 날짜와 시각으로 본다.
            "(?<!\\d)(?=[\\d\\s.-]*\\d{3})\\d(?:\\s?[-.]?\\s?\\d){8,}"));

    private PersonalInfoMasker() {
    }

    public static String mask(String text) {
        Matcher matcher = PERSONAL_INFO.matcher(text);
        return matcher.replaceAll(found -> matcher.group("date") == null ? MASK : found.group());
    }
}
