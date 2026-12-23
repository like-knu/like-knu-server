package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.external.expo.ExpoPushTokensInvalidatedEvent;
import com.woopaca.likeknu.repository.DeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class InvalidPushTokenCleaner {

    private final DeviceRepository deviceRepository;

    @Transactional
    @EventListener
    public void onTokensInvalidated(ExpoPushTokensInvalidatedEvent event) {
        int cleared = deviceRepository.clearExpoPushTokens(event.tokens());
        log.info("[InvalidPushTokenCleaner] 만료된 푸시 토큰 {}건 정리", cleared);
    }
}
