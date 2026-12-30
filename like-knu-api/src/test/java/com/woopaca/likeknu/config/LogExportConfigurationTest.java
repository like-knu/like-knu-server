package com.woopaca.likeknu.config;

import ch.qos.logback.classic.Logger;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.boot.opentelemetry.autoconfigure.logging.OpenTelemetryLoggingAutoConfiguration;
import org.springframework.boot.opentelemetry.autoconfigure.logging.otlp.OtlpLoggingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class LogExportConfigurationTest {

    private final BlockingQueue<String> requests = new LinkedBlockingQueue<>();
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenTelemetrySdkAutoConfiguration.class,
                    OpenTelemetryLoggingAutoConfiguration.class, OtlpLoggingAutoConfiguration.class))
            .withUserConfiguration(LogExportConfiguration.class);

    private HttpServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/logs", exchange -> {
            requests.add(exchange.getRequestHeaders().getFirst("Authorization") + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("전송 주소가 있으면 로그와 예외를 인증 정보와 함께 보낸다")
    void exportLogs() {
        contextRunner.withPropertyValues(
                "management.opentelemetry.logging.export.schedule-delay=100ms",
                "management.opentelemetry.logging.export.otlp.endpoint=http://localhost:"
                        + server.getAddress().getPort() + "/v1/logs",
                "management.opentelemetry.logging.export.otlp.headers.Authorization=test-token"
        ).run(context -> {
            LoggerFactory.getLogger("export-test").error("전송 확인", new IllegalStateException("원인"));

            String request = requests.poll(10, TimeUnit.SECONDS);

            assertThat(request).startsWith("test-token").contains("전송 확인", "IllegalStateException", "원인");
        });

        assertThat(rootLogger().getAppender("OTLP")).isNull();
    }

    @Test
    @DisplayName("전송 주소가 없으면 켜지지 않는다")
    void disabledWithoutEndpoint() {
        contextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(LogExportConfiguration.class);
            assertThat(rootLogger().getAppender("OTLP")).isNull();
        });
    }

    private Logger rootLogger() {
        return (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
    }
}
