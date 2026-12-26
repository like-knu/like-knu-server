package com.woopaca.likeknu.service.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.woopaca.likeknu.service.chat.PersonalInfoMasker.MASK;
import static org.assertj.core.api.Assertions.assertThat;

class PersonalInfoMaskerTest {

    @DisplayName("개인정보로 보이는 값을 가린다")
    @ParameterizedTest
    @ValueSource(strings = {"010-0000-0000", "01000000000", "010 0000 0000", "010.0000.0000", "+82 10-0000-0000",
            "041-000-0000", "000000-3000000", "0000003000000", "test.user+1@example.ac.kr", "0000-0000-0000-0000",
            "0000 0000 0000 0000", "3000-000000-00000", "M00000000", "m000A0000", "000-000000-00-000", "00-00-000000-00",
            "202600000", "000 000 000000", "000.000.000000", "000 - 000 - 000000", "00 00 000000 00"})
    void should_mask(String value) {
        assertThat(PersonalInfoMasker.mask("내 정보는 " + value + "이야. 장학금 돼?"))
                .isEqualTo("내 정보는 " + MASK + "이야. 장학금 돼?");
    }

    @DisplayName("날짜, 시각, 금액, 학번 앞자리는 가리지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"2026-12-26 식단", "2026. 12. 24. ~ 2026. 12. 28.", "20261226 일정", "2026-12-24~2026-12-28",
            "2026-12-24 14:00 출발", "20261224 1400 버스", "2026.12.24 2026.12.28", "12.24 12.28 10:00 행사",
            "26학번 12월 28일 16:00까지", "10,700원 1000000원 미만", "2026-2027학년도 겨울", "A101호 9시 30분"})
    void should_keepOrdinaryNumbers(String question) {
        assertThat(PersonalInfoMasker.mask(question)).isEqualTo(question);
    }
}
