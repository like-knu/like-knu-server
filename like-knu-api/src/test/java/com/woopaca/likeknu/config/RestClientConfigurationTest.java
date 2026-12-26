package com.woopaca.likeknu.config;

import com.sun.net.httpserver.HttpServer;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.collector.bus.dto.KakaoRealtimeBusInformation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RestClientConfigurationTest {

    @Autowired
    RestClient restClient;
    @Autowired
    @Qualifier("announcementBodyRestClient")
    RestClient announcementBodyRestClient;
    @Autowired
    AnnouncementBodyClient announcementBodyClient;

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

    @DisplayName("챗봇이 공지 원문을 읽는 연결을 모두 써도 같은 사이트의 공지를 수집할 수 있다")
    @Test
    void should_keepCollecting_when_announcementBodyConnectionsAreBusy() throws Exception {
        assertThat(ReflectionTestUtils.getField(announcementBodyClient, "restClient"))
                .isSameAs(announcementBodyRestClient);
        int connections = RestClientConfiguration.ANNOUNCEMENT_BODY_CONNECTIONS;
        CountDownLatch opened = new CountDownLatch(connections);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newCachedThreadPool();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/body", exchange -> {
            opened.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.createContext("/list", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();

        try {
            for (int i = 0; i < connections; i++) {
                executor.submit(() -> announcementBodyRestClient.get().uri(url + "/body").retrieve().toBodilessEntity());
            }
            assertThat(opened.await(5, TimeUnit.SECONDS)).isTrue();

            assertThat(restClient.get().uri(url + "/list").retrieve().toBodilessEntity().getStatusCode().value())
                    .isEqualTo(204);
        } finally {
            release.countDown();
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
