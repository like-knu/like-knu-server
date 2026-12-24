package com.woopaca.likeknu.service.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnnouncementTitlesTest {

    @DisplayName("말머리나 기호만 다르거나 50자에서 잘린 제목은 같은 공지로 본다")
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[장학] 2027학년도 1학기 국가장학금 신청 안내 | ★2027학년도 1학기 국가장학금 신청 안내★",
            "안내 - 2026학년도 동계방학 국가근로 장학생 모집 안내 | 2026학년도 동계방학 국가근로 장학생 모집 안내",
            "2026학년도 2학기 사회봉사 교과목(사회봉사 이해와 실천)의 제2차 기본교육 실시를 안내하는 글 | 2026학년도 2학기 사회봉사 교과목(사회봉사 이해와 실천)의 제2차 기본교육 실시를 안내하는 글입니다 많은 참여",
    })
    void same(String first, String second) {
        assertThat(AnnouncementTitles.isSame(first, second)).isTrue();
        assertThat(AnnouncementTitles.isSame(second, first)).isTrue();
    }

    @DisplayName("차수, 학기, 바뀐 내용이 다르면 다른 공지로 본다")
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "KNU Spec-Up 프로그램(1차) 신청 안내 | KNU Spec-Up 프로그램(2차) 신청 안내",
            "2027학년도 1학기 수강신청 안내 | 2027학년도 2학기 수강신청 안내",
            "[재공고] 근로장학생 선발 안내 | 근로장학생 선발 안내",
            "근로장학생 선발 안내 | 근로장학생 선발 안내 결과",
            "수강신청 안내 | 2027학년도 수강신청 안내",
            "공지 | 안내 공지",
    })
    void different(String first, String second) {
        assertThat(AnnouncementTitles.isSame(first, second)).isFalse();
        assertThat(AnnouncementTitles.isSame(second, first)).isFalse();
    }
}
