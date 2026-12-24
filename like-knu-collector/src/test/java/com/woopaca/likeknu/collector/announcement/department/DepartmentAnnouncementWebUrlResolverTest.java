package com.woopaca.likeknu.collector.announcement.department;

import com.woopaca.likeknu.collector.announcement.studentnews.StudentNewsURLExtractor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DepartmentAnnouncementWebUrlResolverTest {

    private static final String NOTICE = "https://lise.kongju.ac.kr/bbs/ZA0370/1149/415897/artclView.do";
    private static final String NOTICE_WEB = "https://lise.kongju.ac.kr/ZA0370/9958/subview.do"
            + "?enc=Zm5jdDF8QEB8JTJGYmJzJTJGWkEwMzcwJTJGMTE0OSUyRjQxNTg5NyUyRmFydGNsVmlldy5kbyUzRg%3D%3D";
    private static final String OTHER_BOARD = "https://lise.kongju.ac.kr/bbs/ZA0370/1150/298243/artclView.do";
    private static final String OTHER_BOARD_WEB = "https://lise.kongju.ac.kr/ZA0370/9959/subview.do"
            + "?enc=Zm5jdDF8QEB8JTJGYmJzJTJGWkEwMzcwJTJGMTE1MCUyRjI5ODI0MyUyRmFydGNsVmlldy5kbyUzRg%3D%3D";

    private final StudentNewsURLExtractor urlExtractor = mock(StudentNewsURLExtractor.class);
    private final DepartmentAnnouncementWebUrlResolver resolver = new DepartmentAnnouncementWebUrlResolver(urlExtractor);

    @Test
    @DisplayName("게시판마다 한 번만 요청하고 나머지 글의 주소는 같은 규칙으로 만든다")
    void requestsOncePerBoard() {
        String first = "https://lise.kongju.ac.kr/bbs/ZA0370/1149/1/artclView.do";
        when(urlExtractor.extractRedirectURL(first)).thenReturn("https://lise.kongju.ac.kr/ZA0370/9958/subview.do"
                + "?enc=Zm5jdDF8QEB8JTJGYmJzJTJGWkEwMzcwJTJGMTE0OSUyRjElMkZhcnRjbFZpZXcuZG8lM0Y%3D");
        when(urlExtractor.extractRedirectURL(OTHER_BOARD)).thenReturn(OTHER_BOARD_WEB);

        assertThat(resolver.resolve(List.of(first, NOTICE, OTHER_BOARD)))
                .hasSize(3)
                .containsEntry(NOTICE, NOTICE_WEB)
                .containsEntry(OTHER_BOARD, OTHER_BOARD_WEB);
        verify(urlExtractor, times(2)).extractRedirectURL(anyString());
    }

    @Test
    @DisplayName("홈페이지 주소를 찾지 못하거나 규칙이 다르면 글마다 요청한 주소를 쓴다")
    void requestsEachWhenUnpredictable() {
        when(urlExtractor.extractRedirectURL(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        String second = "https://lise.kongju.ac.kr/bbs/ZA0370/1149/2/artclView.do";

        assertThat(resolver.resolve(List.of(NOTICE, second)))
                .containsEntry(NOTICE, NOTICE)
                .containsEntry(second, second);
    }
}
