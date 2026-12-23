package com.woopaca.likeknu.external.expo;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.stream.IntStream;

@Slf4j
@Component
public class ExpoPushClient {

    private static final String EXPO_PUSH_URL = "https://exp.host/--/api/v2/push/send";
    private static final int BATCH_SIZE = 100;
    private static final String DEVICE_NOT_REGISTERED = "DeviceNotRegistered";

    private final RestClient restClient;
    private final ApplicationEventPublisher eventPublisher;

    public ExpoPushClient(RestClient restClient, ApplicationEventPublisher eventPublisher) {
        this.restClient = restClient;
        this.eventPublisher = eventPublisher;
    }

    @Async
    public void sendAsync(List<ExpoPushMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        for (int i = 0; i < messages.size(); i += BATCH_SIZE) {
            List<ExpoPushMessage> chunk = messages.subList(i, Math.min(i + BATCH_SIZE, messages.size()));
            send(chunk);
        }
    }

    private void send(List<ExpoPushMessage> chunk) {
        try {
            JsonNode response = restClient.post()
                    .uri(EXPO_PUSH_URL)
                    .header("Accept", MediaType.APPLICATION_JSON_VALUE)
                    .header("Accept-Encoding", "gzip, deflate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(chunk)
                    .retrieve()
                    .body(JsonNode.class);
            log.info("[ExpoPushClient] {}건 전송 완료. response: {}", chunk.size(), response);
            publishInvalidatedTokens(chunk, response);
        } catch (Exception e) {
            log.warn("[ExpoPushClient] Expo 푸시 전송 실패. size: {}, error: {}", chunk.size(), e.getMessage());
        }
    }

    /**
     * Expo는 요청한 메시지와 같은 순서로 결과(ticket)를 반환한다.
     */
    private void publishInvalidatedTokens(List<ExpoPushMessage> chunk, JsonNode response) {
        JsonNode tickets = response == null ? null : response.path("data");
        if (tickets == null || !tickets.isArray() || tickets.size() != chunk.size()) {
            return;
        }

        List<String> invalidated = IntStream.range(0, chunk.size())
                .filter(i -> DEVICE_NOT_REGISTERED.equals(tickets.get(i).path("details").path("error").asText()))
                .mapToObj(i -> chunk.get(i).to())
                .toList();
        if (!invalidated.isEmpty()) {
            eventPublisher.publishEvent(new ExpoPushTokensInvalidatedEvent(invalidated));
        }
    }
}
