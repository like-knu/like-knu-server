package com.woopaca.likeknu.collector.announcement.content;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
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

    @DisplayName("본문의 이미지만 찾고, 그 홈페이지에 있는 것만 받는다")
    @Test
    void should_downloadImages() {
        server.expect(requestTo("https://www.kongju.ac.kr/bbs/KNU/1/2/artclView.do"))
                .andRespond(withSuccess("""
                        <img src="/logo.png"><div class="view-con"><img src="/a 1.png"><img src=""><img src="/a 1.png"></div>
                        """, HTML));
        server.expect(requestTo("https://www.kongju.ac.kr/a%201.png"))
                .andRespond(withSuccess(new byte[]{1}, MediaType.IMAGE_PNG));
        server.expect(requestTo("https://library.kongju.ac.kr/pyxis-api/1/bulletins/1/sjang2"))
                .andRespond(withSuccess("""
                        {"data": {"content": "<p><img src='/b.png'/></p>"}}""", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://homepage.kongju.ac.kr/c.png"))
                .andRespond(withSuccess(new byte[]{2}, MediaType.IMAGE_PNG));
        server.expect(requestTo("https://dormi.kongju.ac.kr/getImage?idx=1&seq=2"))
                .andRespond(withStatus(HttpStatus.MOVED_PERMANENTLY)
                        .location(URI.create("https://dormi.kongju.ac.kr/getImage/?idx=1&seq=2")));
        server.expect(requestTo("https://dormi.kongju.ac.kr/getImage/?idx=1&seq=2"))
                .andRespond(withSuccess(new byte[]{3}, MediaType.IMAGE_PNG));
        server.expect(requestTo("https://dormi.kongju.ac.kr/moved"))
                .andRespond(withStatus(HttpStatus.FOUND).location(URI.create("https://example.com/")));
        server.expect(requestTo("https://homepage.kongju.ac.kr/maintenance.png"))
                .andRespond(withSuccess("<html>점검 중</html>", HTML));

        String url = "https://www.kongju.ac.kr/bbs/KNU/1/2/artclView.do";
        assertThat(client.fetchImages(url)).containsExactly("/a 1.png");
        assertThat(client.downloadImage(url, "/a 1.png")).hasValueSatisfying(
                file -> assertThat(file).containsExactly(1));
        assertThat(client.downloadImage(url, "https://example.com/a.png")).isEmpty();
        assertThat(client.downloadImage(url, "data:image/png;base64,AAAA")).isEmpty();
        assertThat(client.fetchImages("https://library.kongju.ac.kr/#/bbs/notice/sjang2")).containsExactly("/b.png");
        assertThat(client.fetchImages("https://example.com/1")).isEmpty();
        assertThat(client.downloadImage("https://engedu.kongju.ac.kr/1", "http://homepage.kongju.ac.kr/c.png"))
                .hasValueSatisfying(file -> assertThat(file).containsExactly(2));
        assertThat(client.downloadImage("https://dormi.kongju.ac.kr/1", "/getImage?idx=1&seq=2"))
                .hasValueSatisfying(file -> assertThat(file).containsExactly(3));
        assertThatThrownBy(() -> client.downloadImage("https://dormi.kongju.ac.kr/1", "/moved"))
                .isInstanceOf(RestClientException.class);
        assertThat(client.downloadImage("https://engedu.kongju.ac.kr/1", "https://rd.kongju.ac.kr/c.png")).isEmpty();
        assertThatThrownBy(() -> client.downloadImage("https://engedu.kongju.ac.kr/1",
                "https://homepage.kongju.ac.kr/maintenance.png")).isInstanceOf(RestClientException.class);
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

    @DisplayName("홈페이지와 생활관 공지에서 첨부파일의 이름과 내려받는 주소를 읽는다")
    @Test
    void should_findAttachments() {
        assertThat(parser.parseAttachments("""
                <div class="view-file"><a href="/bbs/KNU/2132/663315/download.do"> 안내문.pdf </a>
                <a href="/bbs/KNU/2132/663315/synapView.do">미리보기</a></div>"""))
                .containsExactly(new AnnouncementAttachment("안내문.pdf", "/bbs/KNU/2132/663315/download.do"));
        assertThat(parser.parseAttachments("""
                <div class="board-view-file"><dt><a href="#">첨부파일</a></dt><p class="file"><span><img src="hwp.gif">안내문.hwp
                </span> <a href="/HOME/board/getFile/?idx=1&seq=1">내려받기</a></p></div>"""))
                .containsExactly(new AnnouncementAttachment("안내문.hwp", "/HOME/board/getFile/?idx=1&seq=1"));
        assertThat(client.fetchAttachments("https://library.kongju.ac.kr/#/bbs/notice/1")).isEmpty();
        assertThat(client.fetchAttachments("https://example.com/1")).isEmpty();
    }

    @DisplayName("학교가 지웠거나 주소가 잘못된 파일은 비어 있고, 공백이 있는 주소는 내려받는다")
    @Test
    void should_returnEmpty_when_fileIsMissing() {
        String page = "https://www.kongju.ac.kr/bbs/KNU/2132/1/artclView.do";
        server.expect(requestTo("https://www.kongju.ac.kr/download/1")).andRespond(withResourceNotFound());
        server.expect(requestTo("https://www.kongju.ac.kr/download/a%20b")).andRespond(
                withSuccess(new byte[]{1}, MediaType.APPLICATION_OCTET_STREAM));

        assertThat(client.download(page, new AnnouncementAttachment("안내문.pdf", "/download/1"))).isEmpty();
        assertThat(client.download(page, new AnnouncementAttachment("안내문.pdf", "/download/a b"))).isPresent();
        assertThat(client.download(page, new AnnouncementAttachment("안내문.pdf", "/download/{1}"))).isEmpty();
    }

    @DisplayName("같은 홈페이지에 있는 크지 않은 파일만 내려받는다")
    @Test
    void should_downloadOnlyFromSameHomepage() {
        String page = "https://www.kongju.ac.kr/bbs/KNU/2132/1/artclView.do";
        AnnouncementAttachment attachment = new AnnouncementAttachment("안내문.pdf", "/bbs/KNU/2132/9/download.do");
        server.expect(requestTo("https://www.kongju.ac.kr/bbs/KNU/2132/9/download.do"))
                .andRespond(withSuccess(new byte[]{1, 2}, MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo("https://www.kongju.ac.kr/bbs/KNU/2132/9/download.do")).andRespond(withSuccess(
                new byte[AnnouncementBodyClient.MAX_FILE_SIZE + 1], MediaType.APPLICATION_OCTET_STREAM));
        server.expect(requestTo("https://www.kongju.ac.kr/bbs/KNU/2132/9/download.do")).andRespond(withServerError());

        assertThat(client.download(page, attachment)).contains(new byte[]{1, 2});
        assertThat(client.download(page, attachment)).isEmpty();
        assertThatThrownBy(() -> client.download(page, attachment)).isInstanceOf(RestClientException.class);
        for (String link : List.of("https://example.com/download", "http://www.kongju.ac.kr/download",
                "https://business.kongju.ac.kr/download")) {
            assertThat(client.download(page, new AnnouncementAttachment("안내문.pdf", link))).isEmpty();
        }
    }
}
