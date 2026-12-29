package com.woopaca.likeknu.collector.announcement.content;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * 학교 홈페이지와 학과는 .view-con, 생활관은 .board-view-data에 본문이 있다.
 */
@Component
public class AnnouncementBodyParser {

    private static final String BODY = ".view-con, .board-view-data";
    private static final String BODY_IMAGES = ".view-con img, .board-view-data img, .board-view-data-img img";
    private static final String ATTACHMENTS = ".view-file a[href*=download], .board-view-file .file span";

    /** 학교 홈페이지와 학과는 글이 없다는 화면을, 생활관은 안내 문구가 담긴 스크립트를 보낸다. */
    private static final String HOMEPAGE_DELETED = "게시물이(가) 없습니다";
    private static final String DORMITORY_DELETED = "script[data-response*=이미 삭제되었거나 존재하지 않는 게시글]";
    private static final String LIBRARY_DELETED = "error.idNotFound";

    /** @throws AnnouncementDeletedException 학교가 글이 없다고 답했을 때 */
    public Optional<AnnouncementBody> parsePage(String pageSource) {
        if (pageSource == null) {
            return Optional.empty();
        }
        Document page = Jsoup.parse(pageSource);
        Element body = page.selectFirst(BODY);
        if (body == null) {
            if (page.text().contains(HOMEPAGE_DELETED) || page.selectFirst(DORMITORY_DELETED) != null) {
                throw new AnnouncementDeletedException();
            }
            return Optional.empty();
        }
        return Optional.of(new AnnouncementBody(HtmlText.from(body), !page.select(BODY_IMAGES).isEmpty(),
                names(page.select(ATTACHMENTS).eachText())));
    }

    /** 내려받을 수 있는 첨부파일. 생활관은 이름과 주소가 나뉘어 있다. */
    public List<AnnouncementAttachment> parseAttachments(String pageSource) {
        if (pageSource == null) {
            return List.of();
        }
        Document page = Jsoup.parse(pageSource);
        Stream<AnnouncementAttachment> homepage = page.select(".view-file a[href*=download]")
                .stream()
                .map(link -> new AnnouncementAttachment(link.text().strip(), link.attr("href")));
        Stream<AnnouncementAttachment> dormitory = page.select(".board-view-file .file:has(span):has(a[href*=getFile])")
                .stream()
                .map(file -> new AnnouncementAttachment(
                        file.select("span").text().strip(), file.select("a[href*=getFile]").attr("href")));
        return Stream.concat(homepage, dormitory)
                .filter(attachment -> !attachment.name().isEmpty())
                .distinct()
                .toList();
    }

    /** @return 본문에 있는 이미지 주소. 화면에 적힌 그대로라 상대 주소일 수 있다. */
    public List<String> parseImages(String pageSource) {
        return pageSource == null ? List.of() : links(Jsoup.parse(pageSource).select(BODY_IMAGES));
    }

    public List<String> parseLibraryImages(JsonNode response) {
        return links(Jsoup.parseBodyFragment(response.path("data").path("content").asString("")).select("img"));
    }

    private static List<String> links(Elements images) {
        return images.eachAttr("src")
                .stream()
                .filter(link -> !link.isBlank())
                .distinct()
                .toList();
    }

    /**
     * 응답에 있는 작성자 정보는 쓰지 않는다.
     *
     * @throws AnnouncementDeletedException 도서관이 글이 없다고 답했을 때
     */
    public Optional<AnnouncementBody> parseLibrary(JsonNode response) {
        if (LIBRARY_DELETED.equals(response.path("code").asString(""))) {
            throw new AnnouncementDeletedException();
        }
        JsonNode article = response.path("data");
        JsonNode content = article.path("content");
        if (!content.isString() || article.path("isPrivate").asBoolean(false)) {
            return Optional.empty();
        }
        Element body = Jsoup.parseBodyFragment(content.asString()).body();
        List<String> attachments = StreamSupport.stream(article.path("attachments").spliterator(), false)
                .map(attachment -> attachment.path("logicalName").asString(""))
                .toList();
        return Optional.of(new AnnouncementBody(
                HtmlText.from(body), !body.select("img").isEmpty(), names(attachments)));
    }

    private List<String> names(List<String> attachments) {
        return attachments.stream()
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .distinct()
                .toList();
    }
}
