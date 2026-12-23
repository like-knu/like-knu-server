package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceNotification;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 알림 종류를 가리지 않는 공통 발송 서비스.
 * 수신 여부는 알림 종류마다 다르게 설정하므로, 받을 기기는 호출하는 도메인 서비스가 골라서 넘긴다.
 */
@Service
@RequiredArgsConstructor
public class PushNotificationService {

    private final NotificationRepository notificationRepository;
    private final DeviceNotificationRepository deviceNotificationRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 알림 내역에 저장하고 푸시를 보낸다. 푸시 토큰이 없는 기기도 내역에서는 볼 수 있다.
     */
    @Transactional
    public void publish(PushNotification push, List<Device> recipients) {
        publish(push, recipients, device -> true);
    }

    /**
     * 모든 수신자의 알림 내역에 저장하고, shouldPush를 만족하는 기기에만 푸시를 보낸다.
     */
    @Transactional
    public void publish(PushNotification push, List<Device> recipients, Predicate<Device> shouldPush) {
        if (recipients.isEmpty()) {
            return;
        }

        Notification notification = notificationRepository.save(Notification.create(
                push.type(), push.title(), push.body(), push.url(), push.targetId(), push.expiresAt()));
        deviceNotificationRepository.saveAll(recipients.stream()
                .map(device -> DeviceNotification.of(device, notification, shouldPush.test(device)))
                .toList());

        dispatch(push, notification.getId(), recipients.stream().filter(shouldPush).toList());
    }

    /**
     * 알림 내역에 저장하지 않고 푸시만 보낸다.
     */
    public void pushOnly(PushNotification push, List<Device> recipients) {
        dispatch(push, null, recipients);
    }

    private void dispatch(PushNotification push, String notificationId, List<Device> recipients) {
        Map<String, String> data = createData(push, notificationId);
        List<ExpoPushMessage> messages = recipients.stream()
                .map(Device::getExpoPushToken)
                .filter(StringUtils::hasText)
                .distinct()
                .map(token -> ExpoPushMessage.of(token, push.title(), push.body(), data))
                .toList();
        if (!messages.isEmpty()) {
            eventPublisher.publishEvent(new PushDispatchEvent(push.type(), messages.size(), messages));
        }
    }

    private Map<String, String> createData(PushNotification push, String notificationId) {
        Map<String, String> data = new HashMap<>(push.data());
        data.put("type", push.type().name());
        if (push.url() != null) {
            data.put("url", push.url());
        }
        if (push.targetId() != null) {
            data.put("targetId", push.targetId());
        }
        if (notificationId != null) {
            data.put("notificationId", notificationId);
        }
        return Map.copyOf(data);
    }
}
