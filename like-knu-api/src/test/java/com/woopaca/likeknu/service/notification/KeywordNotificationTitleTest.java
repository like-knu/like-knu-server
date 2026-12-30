package com.woopaca.likeknu.service.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KeywordNotificationTitleTest {

    @Test
    @DisplayName("키워드가 둘이면 함께 보여주고, 길거나 셋 이상이면 첫 키워드와 나머지 개수로 줄인다")
    void summarizesKeywords() {
        assertThat(title("장학금")).isEqualTo("'장학금' 키워드 공지가 올라왔어요");
        assertThat(title("근로", "방학")).isEqualTo("'근로', '방학' 키워드 공지가 올라왔어요");
        assertThat(title("국가장학금", "근로장학생")).isEqualTo("'국가장학금', '근로장학생' 키워드 공지가 올라왔어요");
        assertThat(title("국가장학금", "근로장학생들")).isEqualTo("'국가장학금' 외 1개 키워드 공지가 올라왔어요");
        assertThat(title("토익", "특강", "모집")).isEqualTo("'토익' 외 2개 키워드 공지가 올라왔어요");
    }

    @Test
    @DisplayName("다른 키워드에 포함된 키워드는 빼고 센다")
    void hidesContainedKeywords() {
        assertThat(title("장학", "국가장학금", "장학금")).isEqualTo("'국가장학금' 키워드 공지가 올라왔어요");
        assertThat(title("장학", "장학금", "신청")).isEqualTo("'장학금', '신청' 키워드 공지가 올라왔어요");
    }

    private static String title(String... keywords) {
        return KeywordNotificationTitle.of(List.of(keywords));
    }
}
