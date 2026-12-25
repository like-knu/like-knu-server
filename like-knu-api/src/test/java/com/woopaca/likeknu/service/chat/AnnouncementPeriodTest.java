package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnnouncementPeriodTest {

    @DisplayName("여러 표기로 적힌 신청 기간을 원문 그대로 찾는다")
    @Test
    void should_findPeriodLines() {
        assertThat(AnnouncementPeriod.findLines("""
                2026 공모전을 안내합니다.
                접수기간: 2026. 12. 4.(금) ~ 12. 25.(금)
                수상작은 2027. 1. 11. 게시
                접수기간
                12월 1일 ~ 12월 31일
                신청기간: 선발시까지
                마감: 2026-12-31""")).containsExactly(
                "접수기간: 2026. 12. 4.(금) ~ 12. 25.(금)",
                "접수기간 12월 1일 ~ 12월 31일",
                "신청기간: 선발시까지",
                "마감: 2026-12-31");
    }

    @DisplayName("전화번호는 기간으로 보지 않는다")
    @Test
    void should_ignorePhoneNumber() {
        assertThat(AnnouncementPeriod.findLines("신청 및 문의전화: 041-412-5022"))
                .containsExactly(AnnouncementPeriod.UNKNOWN);
        assertThat(AnnouncementPeriod.findLines("")).containsExactly(AnnouncementPeriod.UNKNOWN);
    }

    @DisplayName("월 없이 날만 적은 마감도 찾고, 날의 수를 센 말은 날짜로 보지 않는다")
    @Test
    void should_findDayOnlyDeadline() {
        assertThat(AnnouncementPeriod.findLines("""
                신청기간: ~ 29일 16시30분까지
                신청기간: 28일까지
                접수기간: 22일(화) 오후 6시까지
                접수기간: * 오늘까지*""")).hasSize(4).doesNotContain(AnnouncementPeriod.UNKNOWN);
        assertThat(AnnouncementPeriod.findLines("모집 후 30일간 근무\n1일 8시간까지 신청 가능\n접수 후 7일 이내 연락"))
                .containsExactly(AnnouncementPeriod.UNKNOWN);
    }

    @DisplayName("평점이나 배수 같은 소수는 날짜로 보지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"신청자격: 직전학기 평점 3.0 이상인 재학생", "신청자격: 평점 3.5 이상", "신청자격: 평점평균 3.5/4.5",
            "신청자격: 성적 평균 3.2", "모집인원의 2.5배수 선발"})
    void should_ignoreDecimal(String line) {
        assertThat(AnnouncementPeriod.findLines(line)).containsExactly(AnnouncementPeriod.UNKNOWN);
    }

    @DisplayName("입시 전형 이름인 수시모집과 공고문 끝의 날짜는 신청 기간으로 보지 않는다")
    @Test
    void should_ignoreAdmissionNameAndSignedDate() {
        assertThat(AnnouncementPeriod.findLines("신입생(수시모집합격자)을 대상으로 입실신청을 받습니다."))
                .containsExactly(AnnouncementPeriod.UNKNOWN);
        assertThat(AnnouncementPeriod.findLines("""
                국립공주대학교 산업과학대학 학생생활관에서는 대학회계직원을 다음과 같이 모집하오니 유능한 인재의 많은 지원을 바랍니다.
                2026년 12월 23일""")).containsExactly(AnnouncementPeriod.UNKNOWN);
    }

    @DisplayName("신청 기간이 없으면 근로 기간 같은 다른 날짜는 구분해서 알린다")
    @Test
    void should_separateOtherDates() {
        assertThat(AnnouncementPeriod.findLines("근로 기간: 1. 1. ~ 2. 19.\n2. 11.까지 근로 가능한 학생")).containsExactly(
                AnnouncementPeriod.UNKNOWN,
                AnnouncementPeriod.OTHER_DATE + "근로 기간: 1. 1. ~ 2. 19.",
                AnnouncementPeriod.OTHER_DATE + "2. 11.까지 근로 가능한 학생");
    }

    @DisplayName("표에 차수별로 적힌 신청 기간을 모두 찾고, 이어지는 발표일은 넣지 않는다")
    @Test
    void should_findEveryRow() {
        assertThat(AnnouncementPeriod.findLines("""
                구분 | 신청기간
                1차 | 2026. 12. 1. ~ 12. 10.
                2차 | 2026. 12. 20.부터 12. 31.까지
                발표 | 2027. 1. 11.""")).containsExactly(
                "구분 | 신청기간 1차 | 2026. 12. 1. ~ 12. 10.",
                "구분 | 신청기간 2차 | 2026. 12. 20.부터 12. 31.까지");
    }

    @DisplayName("다른 일정이 앞에 많아도 신청 기간을 찾고, 신청 기간이 너무 많으면 생략했다고 알린다")
    @Test
    void should_preferApplicationPeriod() {
        assertThat(AnnouncementPeriod.findLines("교육 일시: 12. 1.\n".repeat(4) + "접수기간: ~ 12. 31."))
                .containsExactly("접수기간: ~ 12. 31.");
        assertThat(AnnouncementPeriod.findLines("접수기간: 12. 1.\n".repeat(5)))
                .hasSize(5).last().isEqualTo(AnnouncementPeriod.OMITTED);
    }

    @DisplayName("긴 줄은 신청 기간의 날짜가 남도록 자른다")
    @Test
    void should_keepDate_when_lineIsLong() {
        assertThat(AnnouncementPeriod.findLines(
                "사업 시작 3. 2. | " + "가".repeat(200) + " | 접수기간 12. 15. ~ 12. 31. | " + "나".repeat(200)))
                .singleElement().asString().contains("접수기간 12. 15. ~ 12. 31.").hasSizeLessThan(155);
    }
}
