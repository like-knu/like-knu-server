package com.woopaca.likeknu.collector.announcement.department;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 학과 홈페이지는 모두 같은 시스템을 써서 게시판 구조가 같다.
 */
@Component
public class DepartmentAnnouncementParser {

    /** 일반 글은 2026.12.21, 위에 고정한 글은 2026-12-21로 표시된다. */
    private static final Pattern DATE = Pattern.compile("(\\d{4})[.-](\\d{2})[.-](\\d{2})");

    /**
     * 고정한 글은 일반 목록에 다시 나오지 않으므로 함께 읽는다.
     */
    public List<DepartmentAnnouncement> parse(String pageSource, String boardUrl) {
        if (pageSource == null) {
            return List.of();
        }
        return Jsoup.parse(pageSource, boardUrl)
                .select("table.board-table tbody tr")
                .stream()
                .map(this::parseRow)
                .filter(Objects::nonNull)
                .toList();
    }

    private DepartmentAnnouncement parseRow(Element row) {
        Element link = row.selectFirst("a[href*=artclView]");
        Matcher date = DATE.matcher(row.select("td.td-date").text());
        String title = row.select("td.td-subject strong").text().strip();
        if (link == null || title.isEmpty() || !date.find()) {
            return null;
        }
        // 주소 뒤에 붙는 값이 바뀌어도 같은 글로 보도록 떼어 낸다.
        String url = link.absUrl("href").replaceFirst("[;?#].*$", "");
        return new DepartmentAnnouncement(title, url, LocalDate.of(
                Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)), Integer.parseInt(date.group(3))));
    }
}
