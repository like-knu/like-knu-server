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
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CheonanTimetableClientTest {

    private MockRestServiceServer server;
    private CheonanTimetableClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CheonanTimetableClient(builder.build());
    }

    @Test
    @DisplayName("평일과 주말 출발 시간을 읽고 뒤에 붙은 설명은 버린다")
    void fetchTimetable() {
        server.expect(requestTo(containsString("routeName=143&"))).andRespond(withSuccess("""
                <div class="timeTable"><dl><dt>평일 출발시간</dt><dd>08:20</dd><dd>13:00(저상)</dd></dl></div>
                <div class="timeTable"><dl><dt>주말 출발시간</dt><dd>09:00</dd></dl></div>
                """, MediaType.TEXT_HTML));

        BusTimetable timetable = client.fetchTimetable(route("143"));

        assertThat(timetable.weekdayTimes()).containsExactly(LocalTime.of(8, 20), LocalTime.of(13, 0));
        assertThat(timetable.otherTimes().get("주말")).containsExactly(LocalTime.of(9, 0));
    }

    @Test
    @DisplayName("시간표가 없거나 읽을 수 없거나 호출에 실패하면 예외를 던진다")
    void failWhenPageIsInvalid() {
        server.expect(requestTo(containsString("routeName=1&")))
                .andRespond(withSuccess("<html></html>", MediaType.TEXT_HTML));
        server.expect(requestTo(containsString("routeName=2&"))).andRespond(withSuccess(
                "<div class=\"timeTable\"><dl><dt>평일 출발시간</dt><dd>미정</dd></dl></div>", MediaType.TEXT_HTML));
        server.expect(requestTo(containsString("routeName=3&"))).andRespond(withServerError());

        for (String busNumber : new String[]{"1", "2", "3"}) {
            assertThatThrownBy(() -> client.fetchTimetable(route(busNumber))).isInstanceOf(BusTimetableException.class);
        }
    }

    private TagoRoute route(String busNumber) {
        return new TagoRoute("CAB285000091", busNumber, "고속터미널", "종합터미널", null, null);
    }
}
