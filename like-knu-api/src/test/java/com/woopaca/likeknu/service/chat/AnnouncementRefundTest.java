package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class AnnouncementRefundTest {

    private static final LocalDate POSTED = LocalDate.of(2026, 12, 7);
    private static final String CONTENT = """
            1. 환불 신청기간: 2026. 12. 15.(화) ~ 2027. 1. 4.(월), 일별 09:00 ~ 18:00
            ※ 기간 내 미신청 시 환불 불가(기한엄수), 환불 신청 과목 수강신청은 취소됨
            환불 기준 | 환불 신청일 | 환불액
            계절수업 개시 전까지 | 2026.12.15.(화) ~ 12.22.(화) | 전액
            수업 개시일 1일~3일 | 2026.12.23.(수) ~ 12.26.(토) | 수강료의 6분의 5
            수업 개시일 4일~6일 | 2026.12.28.(월) ~ 12.30.(수) | 수강료의 3분의 2
            수업 개시일 7일~9일 | 2026.12.31.(목) ~ 2027.1.4.(월) | 수강료의 2분의 1
            수업 개시일 10일 이후 | 2027.1.5.(화) ~ | 없음
            4. 환불 신청방법""";

    @DisplayName("첨부파일에서는 바로 위에서 환불을 말한 표에만 적고, 다른 안내의 신청 기간을 쓰지 않는다")
    @Test
    void should_describeOnlyRefundTable_when_attachment() {
        String discount = "감면 신청기간: 1. 2. ~ 1. 3.\n1. 5. ~ 1. 6. | 50%\n1. 7. ~ 1. 8. | 30%";
        String refund = "환불 기준\n2026. 12. 1. ~ 2026. 12. 10. | 전액\n2026. 12. 11. ~ 2026. 12. 20. | 6분의 5";
        LocalDate posted = LocalDate.of(2026, 12, 1);

        String text = AnnouncementRefund.describeAttachment(
                discount + "\n" + refund + "\n문의처", posted, LocalDate.of(2026, 12, 15));

        assertThat(text).startsWith(discount + "\n" + refund + "\n" + AnnouncementRefund.MARK).endsWith("\n문의처")
                .contains("환불액은 '6분의 5'이다.").containsOnlyOnce(AnnouncementRefund.MARK)
                .doesNotContain("신청 기간은 '");
        assertThat(AnnouncementRefund.describeAttachment(discount, posted, posted)).isEqualTo(discount);
        assertThat(AnnouncementRefund.describeAttachment(null, posted, posted)).isNull();
    }

    @DisplayName("오늘 신청했을 때의 환불액을 표 바로 아래에 적는다")
    @ParameterizedTest
    @CsvSource({"2026-12-15,전액", "2026-12-26,수강료의 6분의 5", "2026-12-28,수강료의 3분의 2",
            "2027-01-01,수강료의 2분의 1", "2027-01-04,수강료의 2분의 1", "2027-01-05,없음", "2027-02-01,없음"})
    void should_describeToday(LocalDate today, String amount) {
        assertThat(describe(CONTENT, today)).contains(" | 없음\n" + AnnouncementRefund.MARK)
                .contains("환불액은 '" + amount + "'이다.");
    }

    @DisplayName("표에 없는 날은 환불액을 알 수 없다고 적는다")
    @ParameterizedTest
    @ValueSource(strings = {"2026-12-27", "2026-12-14"})
    void should_notGuess_when_todayIsNotInTable(LocalDate today) {
        assertThat(describe(CONTENT, today)).contains("어느 줄에도 없다", "추측하지 말고")
                .doesNotContain("환불액은 '");
    }

    @DisplayName("환불액이 정해지는 날짜와 신청 기간을 구분하고, 다른 경우를 적은 문장을 나눈다")
    @Test
    void should_separatePeriodAndCases() {
        assertThat(describe(CONTENT, LocalDate.of(2026, 12, 28)))
                .contains("신청 기간은 '2026. 12. 15.(화) ~ 2027. 1. 4.(월), 일별 09:00 ~ 18:00'이다.")
                .contains("환불 불가(기한엄수)\n※ 환불 신청 과목 수강신청은 취소됨 (환불을 신청했을 때의 일이다.");
    }

    @DisplayName("표의 줄 사이에 빠진 날을 적는다")
    @Test
    void should_describeMissingDays() {
        LocalDate today = LocalDate.of(2026, 12, 28);

        assertThat(describe(CONTENT, today))
                .contains("빠진 날은 " + ChatTools.formatDate(LocalDate.of(2026, 12, 27)) + "뿐이다.");
        assertThat(describe(CONTENT.replace("12.26.(토)", "12.25.(금)"), today))
                .contains("빠진 날은 " + ChatTools.formatDate(LocalDate.of(2026, 12, 26)) + "부터 "
                        + ChatTools.formatDate(LocalDate.of(2026, 12, 27)) + "까지뿐이다.");
        assertThat(describe(CONTENT.replace("12.26.(토)", "12.27.(일)"), today)).contains("빠진 날은 없다.");
    }

    @DisplayName("연도를 두 자리로 적거나 빼도 날짜를 읽는다")
    @ParameterizedTest
    @ValueSource(strings = {"'26. 12. 31.(목) ∼ '27. 1. 3.(일)", "26. 12. 31.(목) ∼ 1. 3.(일)", "12. 31. ~ 1. 3."})
    void should_readShortYear(String range) {
        String content = "환불\n앞 | 12. 1. ~ 12. 30. | 전액\n뒤 | " + range + " | 수강료의 2분의 1";

        assertThat(describe(content, LocalDate.of(2027, 1, 2))).contains("환불액은 '수강료의 2분의 1'이다.");
        assertThat(describe(content, LocalDate.of(2027, 1, 4))).contains("어느 줄에도 없다");
    }

    @DisplayName("환불액 표가 없는 본문은 바꾸지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"환불: 방문하여 신청\n- 7. 27.(월) ~ 8. 6.(목)까지", "구분 | 신청기간\n1차 | 12. 1. ~ 12. 10.\n2차 | 12. 20. ~ 12. 31.",
            "환불 불가\n1차 | 12. 1. ~ 12. 10. | 신관캠\n2차 | 12. 20. ~ 12. 31. | 천안캠", ""})
    void should_keepContent_when_noTable(String content) {
        assertThat(describe(content, POSTED)).isEqualTo(content);
    }

    private String describe(String content, LocalDate today) {
        return AnnouncementRefund.describe(content, POSTED, today);
    }
}
