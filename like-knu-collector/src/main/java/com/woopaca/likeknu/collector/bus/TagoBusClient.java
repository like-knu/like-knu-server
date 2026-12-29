package com.woopaca.likeknu.collector.bus;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 국토교통부(TAGO) 버스노선정보, 버스도착정보 API.
 * 호출에 실패하면 빈 목록이 아니라 예외를 던져 "버스 없음"과 구분한다.
 */
@Component
public class TagoBusClient {

    private static final String BASE_URL = "https://apis.data.go.kr/1613000";
    private static final String SUCCESS_CODE = "00";
    private static final int MAX_ROWS = 1000;
    /** 세종시처럼 전체 건수가 실제보다 조금 많은 곳이 있어 이만큼 받으면 다 받은 것으로 본다. */
    private static final double MIN_RECEIVED_RATIO = 0.9;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HHmm");

    private final RestClient restClient;
    private final String serviceKey;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public TagoBusClient(RestClient restClient, @Value("${data-go-kr.service-key:}") String serviceKey) {
        this.restClient = restClient;
        // 설정 파일의 줄 끝 공백은 버리고, 인코딩된 키를 넣어도 두 번 인코딩되지 않게 한다.
        String key = serviceKey.strip();
        this.serviceKey = key.contains("%") ? URLDecoder.decode(key, StandardCharsets.UTF_8) : key;
    }

    public boolean isAvailable() {
        return !serviceKey.isBlank();
    }

    public List<TagoRoute> fetchRoutes(TagoCity city) {
        return fetchAll("/BusRouteInfo/GetRouteNoList", Map.of("cityCode", String.valueOf(city.getCode())),
                item -> new TagoRoute(text(item, "routeid"), text(item, "routeno"),
                        text(item, "startnodenm"), text(item, "endnodenm"),
                        time(item, "startvehicletime"), time(item, "endvehicletime")));
    }

    public List<TagoRouteStop> fetchRouteStops(TagoCity city, String routeId) {
        return fetchAll("/BusRouteInfo/GetRouteAcctoThrghSttnList",
                Map.of("cityCode", String.valueOf(city.getCode()), "routeId", routeId),
                item -> new TagoRouteStop(text(item, "nodeid"), text(item, "nodenm"), number(item, "nodeord")));
    }

    public List<TagoArrival> fetchArrivals(int cityCode, String stopId) {
        return fetch("/ArvlInfo/GetSttnAcctoArvlPrearngeInfoList",
                Map.of("cityCode", String.valueOf(cityCode), "nodeId", stopId),
                item -> new TagoArrival(text(item, "routeid"), number(item, "arrtime")));
    }

    /** 일부만 받으면 빠진 노선을 폐지된 것으로 잘못 볼 수 있어 실패로 본다. */
    private <T> List<T> fetchAll(String path, Map<String, String> parameters, Function<JsonNode, T> mapper) {
        JsonNode body = fetchBody(path, parameters);
        List<T> result = readItems(path, body, mapper);
        int totalCount = body.path("totalCount").asInt(Integer.MAX_VALUE);
        if (result.size() < totalCount * MIN_RECEIVED_RATIO) {
            throw new TagoApiException("%s 전체 %d건 중 %d건만 받음".formatted(path, totalCount, result.size()));
        }
        return result;
    }

    private <T> List<T> fetch(String path, Map<String, String> parameters, Function<JsonNode, T> mapper) {
        return readItems(path, fetchBody(path, parameters), mapper);
    }

    private JsonNode fetchBody(String path, Map<String, String> parameters) {
        byte[] body;
        try {
            body = restClient.get()
                    .uri(createUri(path, parameters))
                    .retrieve()
                    .body(byte[].class);
        } catch (RestClientResponseException e) {
            throw new TagoApiException("%s 응답 코드 %s".formatted(path, e.getStatusCode().value()));
        } catch (RestClientException e) {
            // 주소에 인증키가 있어 원래 예외를 남기지 않는다.
            throw new TagoApiException("%s 호출 실패 (%s)".formatted(path, e.getClass().getSimpleName()));
        }
        return parse(path, body);
    }

    private URI createUri(String path, Map<String, String> parameters) {
        StringBuilder uri = new StringBuilder(BASE_URL).append(path)
                .append("?serviceKey=").append(encode(serviceKey))
                .append("&_type=json&pageNo=1&numOfRows=").append(MAX_ROWS);
        parameters.forEach((name, value) -> uri.append('&').append(name).append('=').append(encode(value)));
        return URI.create(uri.toString());
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private JsonNode parse(String path, byte[] body) {
        try {
            JsonNode response = jsonMapper.readTree(body == null ? new byte[0] : body).path("response");
            String resultCode = response.path("header").path("resultCode").asString("");
            if (!SUCCESS_CODE.equals(resultCode)) {
                throw new TagoApiException("%s 결과 코드 '%s'".formatted(path, resultCode));
            }
            return response.path("body");
        } catch (JacksonException e) {
            throw new TagoApiException("%s 응답을 읽을 수 없음".formatted(path));
        }
    }

    private <T> List<T> readItems(String path, JsonNode body, Function<JsonNode, T> mapper) {
        try {
            // 결과가 없으면 items가 빈 문자열이고, 한 건이면 item이 배열이 아닐 수 있다.
            JsonNode item = body.path("items").path("item");
            List<T> result = new ArrayList<>();
            if (item.isArray()) {
                item.forEach(node -> result.add(mapper.apply(node)));
            } else if (item.isObject()) {
                result.add(mapper.apply(item));
            }
            return result;
        } catch (JacksonException | NumberFormatException e) {
            throw new TagoApiException("%s 응답을 읽을 수 없음".formatted(path));
        }
    }

    private static String text(JsonNode item, String name) {
        return item.path(name).asString("");
    }

    /** "0600" 형식. 없거나 읽을 수 없으면 null */
    private static LocalTime time(JsonNode item, String name) {
        try {
            return LocalTime.parse(text(item, name), TIME_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static int number(JsonNode item, String name) {
        return Integer.parseInt(text(item, name).trim());
    }
}
