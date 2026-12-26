package com.woopaca.likeknu.collector.announcement.library;

import com.woopaca.likeknu.collector.announcement.AnnouncementProperties;
import com.woopaca.likeknu.collector.announcement.dto.Announcement;
import com.woopaca.likeknu.collector.menu.constants.Campus;
import com.woopaca.likeknu.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LibraryAnnouncementParserTest {

    private final LibraryAnnouncementParser parser = new LibraryAnnouncementParser(properties(), new JsonMapper());

    @DisplayName("숫자 ID와 캠퍼스가 비어 있는 공지도 읽는다")
    @Test
    void should_parse_when_idIsNumberAndCampusIsMissing() {
        List<Announcement> announcements = parser.parseLibraryAnnouncements("""
                {"success": true, "data": {"list": [
                  {"id": 101, "title": "열람실 안내", "dateCreated": "2026-12-24 10:20:30", "bulletinTextHead": null},
                  {"id": 102, "title": "휴관 안내", "dateCreated": "2026-12-23 09:00:00"}
                ]}}
                """);

        assertThat(announcements).usingRecursiveComparison().isEqualTo(List.of(
                Announcement.ofLibrary("열람실 안내", "https://library.test/101", LocalDate.of(2026, 12, 24), Campus.ALL),
                Announcement.ofLibrary("휴관 안내", "https://library.test/102", LocalDate.of(2026, 12, 23), Campus.ALL)));
    }

    @DisplayName("JSON이 아닌 응답은 BusinessException으로 바꾼다")
    @Test
    void should_fail_when_responseIsNotJson() {
        assertThatThrownBy(() -> parser.parseLibraryAnnouncements("<html>"))
                .isInstanceOf(BusinessException.class);
    }

    private static AnnouncementProperties properties() {
        AnnouncementProperties properties = new AnnouncementProperties();
        properties.setLibraryAnnouncementPrefixUrl("https://library.test/");
        return properties;
    }
}
