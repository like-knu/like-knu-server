package com.woopaca.likeknu.collector.bus;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 세종시 교통정보시스템의 운행시간표. 사이트 화면이 쓰는 주소라 예고 없이 바뀔 수 있다.
 */
@Component
public class SejongTimetableClient implements BusTimetableClient {

    private static final String URL = "https://bis.sejong.go.kr/web/traffic/searchBusTimeList.do";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HHmm");

    private final RestClient restClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public SejongTimetableClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public TagoCity city() {
        return TagoCity.SEJONG;
    }

    @Override
    public BusTimetable fetchTimetable(TagoRoute route) {
        try {
            byte[] body = restClient.post()
                    .uri(URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body("busRouteId=" + route.routeCode())
                    .retrieve()
                    .body(byte[].class);
            JsonNode times = jsonMapper.readTree(body == null ? new byte[0] : body).path("busTimeList");
            if (!times.isArray()) {
                throw new BusTimetableException("응답에 시간표가 없음");
            }
            Map<String, List<LocalTime>> otherTimes = new HashMap<>();
            otherTimes.put("토요일", readTimes(times, time -> operates(time, "sat_operation_flag")));
            otherTimes.put("휴일", readTimes(times, time -> operates(time, "holidy_operation_flag")));
            // 방학 표시가 하나도 없으면 방학을 따로 구분하지 않는 노선이다.
            if (times.valueStream().anyMatch(time -> operates(time, "vacation_operation_flag"))) {
                otherTimes.put("방학 평일", readTimes(times, time -> operates(time, "week_operation_flag")
                        && operates(time, "vacation_operation_flag")));
            }
            return new BusTimetable(readTimes(times, time -> operates(time, "week_operation_flag")), otherTimes);
        } catch (RestClientException e) {
            throw new BusTimetableException("시간표 호출 실패 (%s)".formatted(e.getClass().getSimpleName()));
        } catch (JacksonException | DateTimeException e) {
            throw new BusTimetableException("시간표를 읽을 수 없음");
        }
    }

    private boolean operates(JsonNode time, String flagName) {
        return "1".equals(time.path(flagName).asString("").strip());
    }

    private List<LocalTime> readTimes(JsonNode times, Predicate<JsonNode> condition) {
        return times.valueStream()
                .filter(condition)
                .map(time -> LocalTime.parse(time.path("departure_time").asString("").strip(), TIME_FORMAT))
                .distinct()
                .sorted()
                .toList();
    }
}
