package com.woopaca.likeknu.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import net.logstash.logback.encoder.LogstashEncoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** JSON 로그는 운영에서만 켜져, Jackson 버전이 맞지 않아도 로컬에서는 드러나지 않는다. */
class JsonFileLogTest {

    @DisplayName("운영에서 쓰는 JSON 로그 한 줄을 만든다")
    @Test
    void should_encodeLogAsJson() {
        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());
        LogstashEncoder encoder = new LogstashEncoder();
        encoder.setContext(context);
        encoder.start();

        byte[] encoded = encoder.encode(new LoggingEvent("test", context.getLogger("api"), Level.ERROR,
                "실패: {}", new IllegalStateException("원인"), new Object[]{"메뉴"}));

        JsonNode log = new JsonMapper().readTree(encoded);
        assertThat(log.path("message").asString()).isEqualTo("실패: 메뉴");
        assertThat(log.path("level").asString()).isEqualTo("ERROR");
        assertThat(log.path("stack_trace").asString()).contains("IllegalStateException");
        assertThat(log.has("@timestamp")).isTrue();
    }
}
