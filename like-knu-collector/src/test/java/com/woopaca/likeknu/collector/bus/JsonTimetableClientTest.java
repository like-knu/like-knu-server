package com.woopaca.likeknu.collector.bus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("공주·세종 시간표 수집 테스트")
class JsonTimetableClientTest {

    private static final TagoRoute ROUTE = new TagoRoute("SJB293000102", "550", "조치원역", "산성동", null, null);

    private MockRestServiceServer server;
    private RestClient restClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
    }

    @Test
    @DisplayName("공주 시간표를 평일과 주말로 나눠 읽는다")
    void fetchGongju() {
        server.expect(requestTo(containsString("routeId=293000102&dateType=1")))
                .andRespond(json("{\"data\":{\"departTimeList\":[{\"departureTime\":\"08:30\"},{\"departureTime\":\"09:00\"}]}}"));
        server.expect(requestTo(containsString("dateType=3")))
                .andRespond(json("{\"data\":{\"departTimeList\":[{\"departureTime\":\"10:00\"}]}}"));

        server.expect(requestTo(containsString("dateType=4")))
                .andRespond(json("{\"data\":{\"departTimeList\":[{\"departureTime\":\"08:30\"},{\"departureTime\":\"09:00\"}]}}"));
        server.expect(requestTo(containsString("dateType=6")))
                .andRespond(json("{\"data\":{\"departTimeList\":[{\"departureTime\":\"11:00\"}]}}"));

        BusTimetable timetable = new GongjuTimetableClient(restClient).fetchTimetable(ROUTE);

        assertThat(timetable.weekdayTimes()).containsExactly(LocalTime.of(8, 30), LocalTime.of(9, 0));
        assertThat(timetable.otherTimes().get("주말")).containsExactly(LocalTime.of(10, 0));
        assertThat(timetable.findDifferentDays()).containsExactly("방학 휴일", "주말");
    }

    @Test
    @DisplayName("세종 시간표를 운행 요일에 따라 나눠 읽고 시간 뒤 공백은 버린다")
    void fetchSejong() {
        server.expect(content().string("busRouteId=293000102")).andRespond(json("""
                {"busTimeList":[
                {"departure_time":"0800","week_operation_flag":"1","sat_operation_flag":"1","holidy_operation_flag":"1","vacation_operation_flag":"0"},
                {"departure_time":"1100 ","week_operation_flag":"1","sat_operation_flag":"1","holidy_operation_flag":"0","vacation_operation_flag":"1"}]}
                """));

        BusTimetable timetable = new SejongTimetableClient(restClient).fetchTimetable(ROUTE);

        assertThat(timetable.weekdayTimes()).containsExactly(LocalTime.of(8, 0), LocalTime.of(11, 0));
        assertThat(timetable.otherTimes().get("토요일")).containsExactly(LocalTime.of(8, 0), LocalTime.of(11, 0));
        assertThat(timetable.otherTimes().get("휴일")).containsExactly(LocalTime.of(8, 0));
        assertThat(timetable.otherTimes().get("방학 평일")).containsExactly(LocalTime.of(11, 0));
    }

    @Test
    @DisplayName("세종 노선에 방학 표시가 하나도 없으면 방학을 비교하지 않는다")
    void ignoreUnusedVacationFlag() {
        server.expect(anything()).andRespond(json("""
                {"busTimeList":[{"departure_time":"0800","week_operation_flag":"1","sat_operation_flag":"1",
                "holidy_operation_flag":"1","vacation_operation_flag":"0"}]}
                """));

        assertThat(new SejongTimetableClient(restClient).fetchTimetable(ROUTE).findDifferentDays()).isEmpty();
    }

    @Test
    @DisplayName("형식이 바뀌거나 호출에 실패하면 예외를 던진다")
    void failWhenResponseIsInvalid() {
        for (BusTimetableClient client : new BusTimetableClient[]{
                new GongjuTimetableClient(restClient), new SejongTimetableClient(restClient)}) {
            server.reset();
            server.expect(anything()).andRespond(json("{}"));
            assertThatThrownBy(() -> client.fetchTimetable(ROUTE)).isInstanceOf(BusTimetableException.class);
            server.reset();
            server.expect(anything()).andRespond(withSuccess("<html></html>", MediaType.TEXT_HTML));
            assertThatThrownBy(() -> client.fetchTimetable(ROUTE)).isInstanceOf(BusTimetableException.class);
            server.reset();
            server.expect(anything()).andRespond(withServerError());
            assertThatThrownBy(() -> client.fetchTimetable(ROUTE)).isInstanceOf(BusTimetableException.class);
        }
    }

    private org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
