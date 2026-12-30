package com.woopaca.likeknu.collector.announcement.attachment;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 표의 이름 열에 적힌 사람을 센다. 합격자나 배정 명단처럼 이름이 나열된 문서를 AI에 보내지 않으려고 쓴다.
 */
final class PeopleNames {

    private static final String PERSON = "(?:학생|신청자|대상자|합격자|선발자|선정자|수상자|당첨자|입상자|참가자|참여자"
            + "|추천자|지원자|근로자|근로학생|장학생|근로장학생)";
    /** "동아리 이름"이나 "건물 이름"은 사람 이름이 아니다. */
    private static final Pattern HEADER = Pattern.compile(".{0,10}성명.{0,10}"
            + "|(?:학번|" + PERSON + ")?이름(?:학번|\\(.*\\))?|" + PERSON + "명?(?:\\(.*\\))?");
    /** 이름 뒤에는 학번이나 "(2학년)" 같은 설명이 붙을 수 있다. */
    private static final Pattern NAME = Pattern.compile(
            "[김이박최정강조윤장임한오서신권황안송류유전홍고문양손배백허남심노하곽성차주우구민진나지엄채원천방공현함변염여추"
                    + "도소석선설마길연위표명기반라왕금옥육인맹제모탁국어은편용][가-힣]{1,3}(?:[^가-힣].*)?");
    /** 신청서는 이름 칸 아래에 다른 칸의 제목이 이어지고, 대상자 칸에는 "신입생"처럼 적기도 한다. */
    private static final Pattern NOT_NAME = Pattern.compile("(?:주소|현주소|연락처|전화|이메일|성별|성명|소속|서명|신청일"
            + "|신청자|지원자|지원|지도교수|은행|은행명|기타|유형|제목|제출|안내|장소|인원|금액|전체|현재|성적|구분|방문|국적|없음"
            + "|[가-힣]*(?:생|학년|번호|일시|사항|학과|학점|학기|학부|전공|과목|여부|사유|기간|대학))(?:[^가-힣].*)?");
    private static final int MAX_PEOPLE = 5;

    private int count;

    /** @param rows 행마다 열 번호와 글자 */
    void add(Iterable<? extends Map<Integer, String>> rows) {
        Map<Integer, Boolean> nameColumns = new HashMap<>();
        for (Map<Integer, String> row : rows) {
            row.forEach((column, text) -> {
                if (HEADER.matcher(text.replaceAll("[\\s/,·]", "")).matches()) {
                    nameColumns.put(column, true);
                } else if (nameColumns.containsKey(column)) {
                    count += (int) Arrays.stream(text.split("[/,\\n]"))
                            .map(part -> part.replaceAll("\\s", ""))
                            .filter(part -> NAME.matcher(part).matches() && !NOT_NAME.matcher(part).matches())
                            .count();
                }
            });
        }
    }

    /** @throws IllegalArgumentException 지금까지 센 사람이 명단으로 볼 만큼 많을 때 */
    void validate() {
        if (count >= MAX_PEOPLE) {
            throw new IllegalArgumentException("이름이 나열된 문서");
        }
    }
}
