package com.woopaca.likeknu.service.mealalarm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class MealMenuSummarizerTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "쌀밥 매운계란국 통소세지볶음 감자카레볶음 닭가슴살샐러드 포기김치 | 매운계란국, 통소세지볶음, 감자카레볶음 외 3개",
            "시래기된장국 안동찜닭 온두부&볶음김치 백김치 | 시래기된장국, 안동찜닭, 온두부&볶음김치 외 1개",
            "비빔밥 우동국물 단무지 김치 | 비빔밥, 우동국물, 단무지 외 1개",
            "쌀밥 김치 깍두기 백김치 | 쌀밥, 김치, 깍두기 외 1개"
    })
    @DisplayName("밥과 김치를 제외한 메뉴를 3개까지 보여준다")
    void summarizesMainDishes(String menus, String expected) {
        assertThat(MealMenuSummarizer.summarize(menus)).contains(expected);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "운영없음", "운영 없음", "운영 안 함", "휴무", "휴일", "돈까스 우동 단무지",
            "휴일 운영 안 함", "동계 방학 기간 운영하지 않습니다", "금일 식당 휴무 안내 드립니다"})
    @DisplayName("메뉴가 4개 미만이거나 운영하지 않는다는 문구면 요약하지 않는다")
    void ignoresClosedNotice(String menus) {
        assertThat(MealMenuSummarizer.summarize(menus)).isEmpty();
    }
}
