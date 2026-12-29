package com.woopaca.likeknu.collector.bus;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * 공주시 교통정보센터의 운행시간표. 사이트 화면이 쓰는 주소라 예고 없이 바뀔 수 있다.
 */
@Component
public class GongjuTimetableClient implements BusTimetableClient {

    private static final String URL =
            "https://its.gongju.go.kr/bus-info/time/bus-operation-time?routeId={routeId}&dateType={dateType}";
    private static final int WEEKDAY = 1;
    private static final int WEEKEND = 3;
    private static final int VACATION_WEEKDAY = 4;
    private static final int VACATION_WEEKEND = 6;

    private final RestClient restClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public GongjuTimetableClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public TagoCity city() {
        return TagoCity.GONGJU;
    }

    @Override
    public BusTimetable fetchTimetable(TagoRoute route) {
        String routeCode = route.routeCode();
        return new BusTimetable(fetchTimes(routeCode, WEEKDAY), Map.of(
                "주말", fetchTimes(routeCode, WEEKEND),
                "방학 평일", fetchTimes(routeCode, VACATION_WEEKDAY),
                "방학 휴일", fetchTimes(routeCode, VACATION_WEEKEND)));
    }

    private List<LocalTime> fetchTimes(String routeCode, int dateType) {
        try {
            byte[] body = restClient.get()
                    .uri(URL, routeCode, dateType)
                    .retrieve()
                    .body(byte[].class);
            JsonNode times = jsonMapper.readTree(body == null ? new byte[0] : body)
                    .path("data")
                    .path("departTimeList");
            if (!times.isArray()) {
                throw new BusTimetableException("응답에 시간표가 없음");
            }
            return times.valueStream()
                    .map(time -> LocalTime.parse(time.path("departureTime").asString("").strip()))
                    .distinct()
                    .sorted()
                    .toList();
        } catch (RestClientException e) {
            throw new BusTimetableException("시간표 호출 실패 (%s)".formatted(e.getClass().getSimpleName()));
        } catch (JacksonException | DateTimeException e) {
            throw new BusTimetableException("시간표를 읽을 수 없음");
        }
    }
}
