package com.woopaca.likeknu.service.chat;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

/**
 * 기기 ID를 꾸며 하루 횟수를 피하지 못하게 IP마다 한 시간의 질문 수를 센다. IP는 메모리에만 두고 매시 비운다.
 */
@Component
@RequiredArgsConstructor
class ChatIpLimiter {

    private final ChatProperties properties;
    private final Map<String, Integer> counts = new HashMap<>();
    private Instant hour = Instant.EPOCH;

    synchronized boolean isExceeded(String ip) {
        resetIfHourPassed();
        return counts.getOrDefault(ip, 0) >= properties.hourlyQuestionsPerIp();
    }

    /** 거절된 질문으로 같은 IP의 다른 학생이 막히지 않게, 질문을 받은 뒤에 부른다. */
    synchronized void record(String ip) {
        resetIfHourPassed();
        counts.merge(ip, 1, Integer::sum);
    }

    private void resetIfHourPassed() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.HOURS);
        if (!now.equals(hour)) {
            hour = now;
            counts.clear();
        }
    }
}
