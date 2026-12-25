package com.woopaca.likeknu.collector.announcement.content;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AnnouncementBodyTest {

    private static final MediaType HTML = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final AnnouncementBodyParser parser = new AnnouncementBodyParser();
    private final AnnouncementBodyClient client = new AnnouncementBodyClient(builder.build(), parser);

    @DisplayName("홈페이지 공지는 주소에 담긴 글 주소를 열어 본문과 첨부파일 이름을 읽는다")
    @Test
    void should_readHomepageArticle() {
        server.expect(requestTo("https://www.kongju.ac.kr/bbs/KNU/2132/437137/artclView.do"))
                .andRespond(withSuccess("""
                        <div class="view-info">작성자 홍길동</div>
                        <div class="view-con"><p>1. 근로기관명<span>: 진로취업지원실</span></p><p>&nbsp;</p>
                        <p>3. 신청기간: 2026. 12. 24.(목)<br>~ 12. 28.(월)</p><script>alert(1)</script></div>
                        <div class="view-file"><a href="/bbs/KNU/2132/663315/download.do"> 신청서.hwp </a>
                        <a href="/bbs/KNU/2132/663315/synapView.do">미리보기</a></div>
                        """, HTML));

        assertThat(client.fetch("https://www.kongju.ac.kr/KNU/16909/subview.do?enc="
                + "Zm5jdDF8QEB8JTJGYmJzJTJGS05VJTJGMjEzMiUyRjQzNzEzNyUyRmFydGNsVmlldy5kbyUzRg%3D%3D"))
                .contains(new AnnouncementBody("""
                        1. 근로기관명: 진로취업지원실
                        3. 신청기간: 2026. 12. 24.(목)
                        ~ 12. 28.(월)""", false, List.of("신청서.hwp")));
    }

    @DisplayName("생활관 공지는 화면에 보이지 않는 옛 안내를 빼고 읽는다")
    @Test
    void should_readDormitoryArticle() {
        server.expect(requestTo("https://dormi.kongju.ac.kr/HOME/board/?mode=V&idx=37638&id=notice&p=1"))
                .andRespond(withSuccess("""
                        <div class="board-view-file"><p class="file"><span><img src="pdf.gif">안내문.pdf</span>
                        <a href="/HOME/board/getFile/?idx=37638">내려받기</a></p></div>
                        <div class="board-view-data"><p>* 자세한 내용은 붙임 참조</p><!--<p>2021년 교육</p>--></div>
                        <div class="board-view-data-img"></div>
                        """, HTML));

        assertThat(client.fetch("https://dormi.kongju.ac.kr/HOME/board/?mode=V&idx=37638&id=notice&p=1"))
                .contains(new AnnouncementBody("* 자세한 내용은 붙임 참조", false, List.of("안내문.pdf")));
    }

    @DisplayName("도서관 공지는 API로 읽고, 이미지만 있으면 빈 본문으로 알린다")
    @Test
    void should_readLibraryArticle() {
        server.expect(requestTo("https://library.kongju.ac.kr/pyxis-api/1/bulletins/1/sjang2"))
                .andRespond(withSuccess("""
                        {"data": {"isPrivate": false, "content": "<p><img src='a.png'/></p>",
                         "worker": {"name": "홍길동"}, "attachments": [{"logicalName": "매뉴얼.pdf"}]}}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.fetch("https://library.kongju.ac.kr/#/bbs/notice/sjang2"))
                .contains(new AnnouncementBody("", true, List.of("매뉴얼.pdf")));
    }

    @DisplayName("학교 홈페이지가 아닌 주소에는 연결하지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"/503.html", "https://example.com/bbs/1", "https://kongju.ac.kr.example.com/",
            "https://evilkongju.ac.kr/", "http://www.kongju.ac.kr/", "https://www.kongju.ac.kr@example.com/"})
    void should_ignoreOtherSites(String url) {
        assertThat(client.fetch(url)).isEmpty();
        server.verify();
    }

    @DisplayName("본문 영역이 없는 화면은 빈 본문과 구분한다")
    @Test
    void should_beEmpty_when_bodyIsMissing() {
        assertThat(parser.parsePage("<html><body>삭제된 글입니다.</body></html>")).isEmpty();
        assertThat(parser.parsePage(null)).isEmpty();
    }

    @DisplayName("학교가 글이 없다고 답하면 삭제된 공지로 알린다")
    @Test
    void should_detectDeletedArticle() {
        assertThatThrownBy(() -> parser.parsePage("<p>알립니다.</p><p>게시물이(가) 없습니다.</p>"))
                .isInstanceOf(AnnouncementDeletedException.class);
        assertThatThrownBy(() -> parser.parsePage("""
                <script src="/a.js" data-response="{&quot;action&quot;:&quot;redirect&quot;,\
                &quot;message&quot;:&quot;이미 삭제되었거나 존재하지 않는 게시글입니다.&quot;}"></script>"""))
                .isInstanceOf(AnnouncementDeletedException.class);
        assertThat(parser.parsePage("<div class='view-con'>게시물이(가) 없습니다</div>")).isPresent();

        server.expect(requestTo("https://library.kongju.ac.kr/pyxis-api/1/bulletins/1/10503"))
                .andRespond(withSuccess("{\"success\": false, \"code\": \"error.idNotFound\"}",
                        MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.fetch("https://library.kongju.ac.kr/#/bbs/notice/10503"))
                .isInstanceOf(AnnouncementDeletedException.class);
    }

    @DisplayName("표는 칸을 나눠 적고, 여러 줄에 걸친 칸은 줄마다 다시 적는다")
    @Test
    void should_keepTableStructure() {
        assertThat(textOf("""
                <table><tr><th>구분</th><th>차수</th><th>기간</th></tr>
                <tr><td rowspan="2">신입생</td><td>1차</td><td><p>1. 4.</p><p>~ 1. 8.</p></td></tr>
                <tr><td>2차</td><td>2. 1.</td></tr>
                <tr><td colspan="2">재학생</td><td>3. 1.</td></tr></table>
                """)).isEqualTo("""
                구분 | 차수 | 기간
                신입생 | 1차 | 1. 4. ~ 1. 8.
                신입생 | 2차 | 2. 1.
                재학생 |  | 3. 1.""");

        assertThat(textOf("<table><tr><td><p>첫 줄</p><p>둘째 줄</p></td></tr></table>")).isEqualTo("첫 줄\n둘째 줄");
    }

    private String textOf(String html) {
        return parser.parsePage("<div class='view-con'>" + html + "</div>").orElseThrow().text();
    }
}
