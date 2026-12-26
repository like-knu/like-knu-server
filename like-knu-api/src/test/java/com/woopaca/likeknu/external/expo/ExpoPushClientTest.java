package com.woopaca.likeknu.external.expo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ExpoPushClientTest {

    @Test
    @DisplayName("DeviceNotRegistered로 응답한 토큰만 만료 이벤트로 발행한다")
    void publishesInvalidatedTokens() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://exp.host/--/api/v2/push/send")).andRespond(withSuccess("""
                {"data": [
                  {"status": "ok", "id": "ticket-1"},
                  {"status": "error", "message": "...", "details": {"error": "DeviceNotRegistered"}},
                  {"status": "error", "message": "...", "details": {"error": "MessageRateExceeded"}},
                  {"status": "error", "message": "...", "details": {"error": {"code": "UNKNOWN"}}}
                ]}
                """, MediaType.APPLICATION_JSON));
        List<Object> events = new ArrayList<>();
        ExpoPushClient client = new ExpoPushClient(builder.build(), events::add);

        client.sendAsync(List.of(message("a"), message("b"), message("c"), message("d")));

        assertThat(events).containsExactly(new ExpoPushTokensInvalidatedEvent(List.of("b")));
        server.verify();
    }

    private ExpoPushMessage message(String token) {
        return ExpoPushMessage.of(token, "제목", "내용", Map.of());
    }
}
