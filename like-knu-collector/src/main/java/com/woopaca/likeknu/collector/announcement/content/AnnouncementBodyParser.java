package com.woopaca.likeknu.collector.announcement.content;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

/**
 * 학교 홈페이지와 학과는 .view-con, 생활관은 .board-view-data에 본문이 있다.
 */
@Component
public class AnnouncementBodyParser {

    private static final String BODY = ".view-con, .board-view-data";
    private static final String BODY_IMAGES = ".view-con img, .board-view-data img, .board-view-data-img img";
    private static final String ATTACHMENTS = ".view-file a[href*=download], .board-view-file .file span";

    public Optional<AnnouncementBody> parsePage(String pageSource) {
        if (pageSource == null) {
            return Optional.empty();
        }
        Document page = Jsoup.parse(pageSource);
        Element body = page.selectFirst(BODY);
        if (body == null) {
            return Optional.empty();
        }
        return Optional.of(new AnnouncementBody(HtmlText.from(body), !page.select(BODY_IMAGES).isEmpty(),
                names(page.select(ATTACHMENTS).eachText())));
    }

    /** 응답에 있는 작성자 정보는 쓰지 않는다. */
    public Optional<AnnouncementBody> parseLibrary(JsonNode article) {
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
