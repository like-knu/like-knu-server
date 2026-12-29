package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class AnnouncementWeekdayTest {

    private static final LocalDate POSTED_DATE = LocalDate.of(2026, 12, 24);

    @DisplayName("날짜와 요일이 맞지 않으면 적힌 그대로와 실제 요일을 함께 알려 준다")
    @Test
    void findMismatches() {
        assertThat(AnnouncementWeekday.findMismatches(
                "신청기한: 2026. 1. 4.(월)까지\n발표: 26.12.24.(수), 면접: 12월 29일(월요일)", POSTED_DATE))
                .containsExactly("'2026. 1. 4.(월)'(2026-01-04은 실제로 일요일, 2027-01-04이면 요일이 맞음)",
                        "'26.12.24.(수)'(2026-12-24은 실제로 목요일)",
                        "'12월 29일(월요일)'(2026-12-29은 실제로 화요일)");
    }

    @DisplayName("요일이 맞거나 날짜가 아니면 찾지 않고, 연도가 없으면 게시일에 가까운 해로 본다")
    @ParameterizedTest
    @ValueSource(strings = {"2026. 12. 28.(월) ~ 12. 29.(화)", "'27. 1. 4.(월) 16:00까지", "1. 4.(월)", "~ 29일(월)까지",
            "2월 30일(월)", "13. 45.(월)", "평점 3.5 (일반)", "12월 29일 16시 30분까지"})
    void findNothing(String content) {
        assertThat(AnnouncementWeekday.findMismatches(content, POSTED_DATE)).isEmpty();
    }
}
