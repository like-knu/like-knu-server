package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceNotification;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(NotificationService.class)
class NotificationServiceTest {

    private static final String DEVICE_ID = "device-1";

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private DeviceNotificationRepository deviceNotificationRepository;

    private Device device;

    @BeforeEach
    void setUp() {
        device = deviceRepository.save(Device.builder()
                .id(DEVICE_ID)
                .campus(Campus.CHEONAN)
                .registeredAt(LocalDateTime.now())
                .build());
    }

    @Test
    @DisplayName("30일이 지난 알림은 읽지 않았어도 읽지 않은 알림 여부에 포함하지 않는다")
    void hasUnreadIgnoresNotificationsOlderThan30Days() {
        saveNotification(LocalDateTime.now().minusDays(31));

        assertThat(notificationService.getNotificationList(DEVICE_ID, PageDto.of(1))).isEmpty();
        assertThat(notificationService.hasUnread(DEVICE_ID)).isFalse();
    }

    @Test
    @DisplayName("최근 30일 이내의 알림을 읽지 않았으면 읽지 않은 알림이 있다고 응답한다")
    void hasUnreadWithin30Days() {
        saveNotification(LocalDateTime.now().minusDays(31));
        saveNotification(LocalDateTime.now().minusDays(1));

        assertThat(notificationService.hasUnread(DEVICE_ID)).isTrue();
    }

    @Test
    @DisplayName("알림 목록의 전체 개수로 최근 30일 이내의 알림 수를 응답한다")
    void totalElements() {
        saveNotification(LocalDateTime.now().minusDays(31));
        saveNotification(LocalDateTime.now().minusDays(2));
        saveNotification(LocalDateTime.now().minusDays(1));
        PageDto pageDto = PageDto.of(1);

        notificationService.getNotificationList(DEVICE_ID, pageDto);

        assertThat(pageDto.getTotalElements()).isEqualTo(2);
    }

    private void saveNotification(LocalDateTime notificationDate) {
        Notification notification = notificationRepository.save(Notification.builder()
                .type(NotificationType.KEYWORD_MATCH)
                .notificationTitle("title")
                .notificationBody("body")
                .notificationUrl("url")
                .notificationDate(notificationDate)
                .build());
        deviceNotificationRepository.save(DeviceNotification.of(device, notification));
    }
}
