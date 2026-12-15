package com.woopaca.likeknu.collector.menu.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class MenuDtoTest {

    @ParameterizedTest(name = "{0}에 수집한 \"{1}\" → {2}")
    @DisplayName("연말·연초에 수집한 식단의 연도를 수집일에 맞게 보정한다")
    @CsvSource({
            // 1월에 수집한 지난 12월 식단은 작년
            "2027-01-01, 2027년 12월 27일, 2026-12-27",
            "2027-01-01, 2026.12.28, 2026-12-28",
            // 1월에 수집한 1월 식단은 올해
            "2027-01-01, 2027년 01월 01일, 2027-01-01",
            // 12월에 수집한 1월 식단은 내년
            "2026-12-31, 2026년 01월 02일, 2027-01-02",
            // 12월에 수집한 12월 식단은 올해
            "2026-12-31, 2026년 12월 27일, 2026-12-27"
    })
    void parseDateAroundNewYear(LocalDate currentDate, String date, LocalDate expected) {
        assertThat(MenuDto.parseDate(date, currentDate)).isEqualTo(expected);
    }
}
