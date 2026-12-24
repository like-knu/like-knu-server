package com.woopaca.likeknu.config;

import com.sun.net.httpserver.HttpServer;
import com.woopaca.likeknu.collector.bus.dto.KakaoRealtimeBusInformation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RestClientConfigurationTest {

    @Autowired
    RestClient restClient;

    @DisplayName("외부 API가 숫자 자리에 null을 보내면 0으로 읽는다")
    @Test
    void should_readNullAsZero_when_fieldIsPrimitive() throws Exception {
        byte[] body = """
                {"lines": [{"name": "100", "arrival": {"arrivalTime": 120, "arrivalTime2": null}}], "unknown": 1}
                """.getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            KakaoRealtimeBusInformation information = restClient.get()
                    .uri("http://127.0.0.1:" + server.getAddress().getPort())
                    .retrieve()
                    .body(KakaoRealtimeBusInformation.class);

            assertThat(information.getArrivalBuses()).singleElement().satisfies(time -> {
                assertThat(time.getRemainingTime()).isEqualTo(120);
                assertThat(time.getSubRemainingTime()).isZero();
            });
        } finally {
            server.stop(0);
        }
    }
}
