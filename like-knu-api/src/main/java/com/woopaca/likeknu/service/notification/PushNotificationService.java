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
import java.util.LinkedHashMap;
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
        publish(push, recipients, shouldPush, Map.of());
    }

    /**
     * 기기마다 다른 제목으로 알림 내역에 저장하고 푸시를 보낸다.
     *
     * @param titles 기기 ID별 제목. 없는 기기에는 push의 제목을 쓴다.
     */
    @Transactional
    public void publish(PushNotification push, List<Device> recipients, Map<String, String> titles) {
        publish(push, recipients, device -> true, titles);
    }

    private void publish(PushNotification push, List<Device> recipients, Predicate<Device> shouldPush,
                         Map<String, String> titles) {
        if (recipients.isEmpty()) {
            return;
        }

        Notification notification = notificationRepository.save(Notification.create(
                push.type(), push.title(), push.body(), push.url(), push.targetId(), push.expiresAt()));
        deviceNotificationRepository.saveAll(recipients.stream()
                .map(device -> DeviceNotification.of(device, notification, shouldPush.test(device),
                        titles.get(device.getId())))
                .toList());

        dispatch(push, notification.getId(), recipients.stream().filter(shouldPush).toList(), titles);
    }

    /**
     * 알림 내역에 저장하지 않고 푸시만 보낸다.
     */
    public void pushOnly(PushNotification push, List<Device> recipients) {
        dispatch(push, null, recipients, Map.of());
    }

    private void dispatch(PushNotification push, String notificationId, List<Device> recipients,
                          Map<String, String> titles) {
        Map<String, String> data = createData(push, notificationId);
        // 같은 토큰을 가진 기기가 여럿이어도 한 번만 보낸다.
        Map<String, ExpoPushMessage> messagesByToken = new LinkedHashMap<>();
        for (Device device : recipients) {
            String token = device.getExpoPushToken();
            if (StringUtils.hasText(token)) {
                String title = titles.getOrDefault(device.getId(), push.title());
                messagesByToken.putIfAbsent(token, ExpoPushMessage.of(token, title, push.body(), data));
            }
        }
        List<ExpoPushMessage> messages = List.copyOf(messagesByToken.values());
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
