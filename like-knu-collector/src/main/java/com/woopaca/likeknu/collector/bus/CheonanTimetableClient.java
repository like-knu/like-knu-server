package com.woopaca.likeknu.collector.bus;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 천안교통정보센터의 노선별 기점 출발 시간표. 공개 API가 아니라 웹페이지를 읽는다.
 */
@Component
public class CheonanTimetableClient implements BusTimetableClient {

    private static final String URL = "https://its.cheonan.go.kr/bis/showBusTimeTable.do"
            + "?routeName={busNumber}&routeDirection=1&relayAreacode=&routeExplain=&stName=&edName="
            + "&fstTime=&lstTime=&routeDLength=&avgTime=";
    private static final Pattern TIME_PATTERN = Pattern.compile("^\\d{1,2}:\\d{2}");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm");

    private final RestClient restClient;

    public CheonanTimetableClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public TagoCity city() {
        return TagoCity.CHEONAN;
    }

    @Override
    public BusTimetable fetchTimetable(TagoRoute route) {
        byte[] page;
        try {
            page = restClient.get()
                    .uri(URL, route.busNumber())
                    .retrieve()
                    .body(byte[].class);
        } catch (RestClientException e) {
            throw new BusTimetableException("시간표 페이지 호출 실패 (%s)".formatted(e.getClass().getSimpleName()));
        }

        Document document = Jsoup.parse(page == null ? "" : new String(page, StandardCharsets.UTF_8));
        return new BusTimetable(readTimes(document, "평일"), Map.of("주말", readTimes(document, "주말")));
    }

    /** "06:00(비고)"처럼 뒤에 설명이 붙기도 한다. */
    private LocalTime parseTime(String text) {
        Matcher matcher = TIME_PATTERN.matcher(text.strip());
        if (!matcher.find()) {
            throw new DateTimeException("시간이 아님");
        }
        return LocalTime.parse(matcher.group(), TIME_FORMAT);
    }

    private List<LocalTime> readTimes(Document document, String dayName) {
        Element timetable = document.select(".timeTable dl")
                .stream()
                .filter(element -> element.select("dt").text().startsWith(dayName))
                .findFirst()
                .orElseThrow(() -> new BusTimetableException("페이지에 %s 시간표가 없음".formatted(dayName)));
        try {
            return timetable.select("dd")
                    .stream()
                    .map(Element::text)
                    .filter(text -> !text.isBlank())
                    .map(this::parseTime)
                    .distinct()
                    .sorted()
                    .toList();
        } catch (DateTimeException e) {
            throw new BusTimetableException("%s 시간표를 읽을 수 없음".formatted(dayName));
        }
    }
}
