package com.woopaca.likeknu.collector.bus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TagoBusClientTest {

    private MockRestServiceServer server;
    private RestClient restClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
    }

    @Test
    @DisplayName("도착 정보를 읽고, 인코딩된 키를 넣어도 두 번 인코딩하지 않는다")
    void fetchArrivals() {
        server.expect(requestTo(containsString("serviceKey=a%2Bb%3D%3D&")))
                .andRespond(success("{\"item\":[{\"routeid\":\"CAB1\",\"arrtime\":\"90\"},{\"routeid\":\"CAB2\",\"arrtime\":300}]}", 2));

        assertThat(client("a%2Bb%3D%3D").fetchArrivals(34010, "CAB285000973"))
                .containsExactly(new TagoArrival("CAB1", 90), new TagoArrival("CAB2", 300));
    }

    @Test
    @DisplayName("한 건이면 배열이 아니어도 읽는다")
    void fetchSingleItem() {
        server.expect(anything()).andRespond(success("{\"item\":{\"routeid\":\"CAB1\",\"arrtime\":90}}", 1));

        assertThat(client("key").fetchArrivals(34010, "CAB285000973")).hasSize(1);
    }

    @Test
    @DisplayName("도착할 버스가 없으면 빈 목록이다")
    void fetchEmpty() {
        server.expect(anything()).andRespond(success("\"\"", 0));

        assertThat(client("key").fetchArrivals(34010, "CAB285000973")).isEmpty();
    }

    @Test
    @DisplayName("노선을 많이 빠뜨리고 주면 실패로 보고, 전체 건수가 조금 다른 것은 넘어간다")
    void failWhenPartial() {
        String items = "{\"item\":[" + String.join(",", Collections.nCopies(137, "{\"routeid\":\"SJB1\"}")) + "]}";
        server.expect(anything()).andRespond(success(items, 140));
        assertThat(client("key").fetchRoutes(TagoCity.SEJONG)).hasSize(137);

        server.reset();
        server.expect(anything()).andRespond(success(items, 200));
        assertThatThrownBy(() -> client("key").fetchRoutes(TagoCity.SEJONG))
                .isInstanceOf(TagoApiException.class)
                .hasMessageContaining("전체 200건 중 137건");
    }

    @Test
    @DisplayName("200으로 온 오류 응답도 실패로 본다")
    void errorBody() {
        server.expect(anything()).andRespond(withSuccess(
                "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"returnReasonCode\":\"22\"}}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client("key").fetchArrivals(34010, "CAB285000973"))
                .isInstanceOf(TagoApiException.class);
    }

    @Test
    @DisplayName("호출에 실패해도 예외에 인증키가 남지 않는다")
    void hideServiceKey() {
        server.expect(anything()).andRespond(withException(new IOException("secret-key")));
        assertThatThrownBy(() -> client("secret-key").fetchArrivals(34010, "CAB285000973"))
                .isInstanceOf(TagoApiException.class)
                .hasNoCause()
                .hasMessageNotContaining("secret-key");

        server.reset();
        server.expect(anything()).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> client("secret-key").fetchArrivals(34010, "CAB285000973"))
                .isInstanceOf(TagoApiException.class)
                .hasMessageContaining("403");
    }

    private TagoBusClient client(String serviceKey) {
        return new TagoBusClient(restClient, serviceKey);
    }

    private org.springframework.test.web.client.ResponseCreator success(String items, int totalCount) {
        return withSuccess("""
                {"response":{"header":{"resultCode":"00"},"body":{"items":%s,"totalCount":%d}}}""".formatted(items, totalCount),
                MediaType.APPLICATION_JSON);
    }
}
