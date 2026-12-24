package com.woopaca.likeknu.collector.announcement.department;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DepartmentAnnouncementParserTest {

    private static final String BOARD_URL = "https://business.kongju.ac.kr/bbs/ZB0431/221/artclList.do";

    private final DepartmentAnnouncementParser parser = new DepartmentAnnouncementParser();

    @Test
    @DisplayName("날짜 형식이 다른 고정 글과 일반 글을 모두 읽고, 주소 뒤에 붙는 값은 떼어 낸다")
    void parsesPinnedAndNormalRows() {
        String page = """
                <table class="board-table horizon1"><tbody>
                <tr class="notice "><td class="td-num"><span>전체게시판공지</span></td>
                  <td class="td-subject"><a href="/bbs/ZB0431/221/436480/artclView.do"><strong>강의평가 안내</strong></a></td>
                  <td class="td-date">2026-12-16</td></tr>
                <tr class=""><td class="td-num">1560</td>
                  <td class="td-subject"><a href="/bbs/ZB0431/221/436864/artclView.do?layout=unknown">
                    <strong>무료등교버스 설문조사 </strong><span class="new">새글</span></a></td>
                  <td class="td-date">2026.12.21</td></tr>
                </tbody></table>
                """;

        assertThat(parser.parse(page, BOARD_URL)).containsExactly(
                new DepartmentAnnouncement("강의평가 안내",
                        "https://business.kongju.ac.kr/bbs/ZB0431/221/436480/artclView.do", LocalDate.of(2026, 12, 16)),
                new DepartmentAnnouncement("무료등교버스 설문조사",
                        "https://business.kongju.ac.kr/bbs/ZB0431/221/436864/artclView.do", LocalDate.of(2026, 12, 21)));
    }

    @Test
    @DisplayName("글이 없거나 응답이 비어 있으면 빈 목록이다")
    void returnsEmptyWithoutRows() {
        assertThat(parser.parse("<table class='board-table'><tbody><tr><td>등록된 글이 없습니다.</td></tr></tbody></table>",
                BOARD_URL)).isEmpty();
        assertThat(parser.parse(null, BOARD_URL)).isEmpty();
    }
}
