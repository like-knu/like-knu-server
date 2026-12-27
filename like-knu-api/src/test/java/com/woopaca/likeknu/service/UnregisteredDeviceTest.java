package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.device.request.ChangeNotificationRequest;
import com.woopaca.likeknu.controller.dto.device.request.DeviceRegistrationRequest;
import com.woopaca.likeknu.controller.dto.keyword.request.KeywordCreateRequest;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.service.lounge.LoungeNotificationSettingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 앱을 처음 켜면 기기를 등록하기 전에 설정을 먼저 조회할 수 있다. */
@DataJpaTest
@Import({DeviceService.class, KeywordService.class, NotificationService.class, LoungeNotificationSettingService.class})
class UnregisteredDeviceTest {

    private static final String DEVICE_ID = "unregistered";

    @Autowired
    private DeviceService deviceService;
    @Autowired
    private KeywordService keywordService;
    @Autowired
    private NotificationService notificationService;
    @Autowired
    private LoungeNotificationSettingService loungeNotificationSettingService;

    @DisplayName("등록하기 전에 조회한 값은 등록한 직후의 값과 같다")
    @Test
    void readsMatchNewlyRegisteredDevice() {
        Settings beforeRegistration = readSettings();

        deviceService.registerDevice(new DeviceRegistrationRequest(
                DEVICE_ID, "ios", null, null, null, Campus.SINGWAN, null, null, null));

        assertThat(beforeRegistration).isEqualTo(new Settings(false, false, 0, true));
        assertThat(readSettings()).isEqualTo(beforeRegistration);
    }

    @DisplayName("등록하지 않은 기기의 설정은 바꿀 수 없다")
    @Test
    void writesAreRejected() {
        assertThatThrownBy(() -> deviceService.changeDeviceNotifications(new ChangeNotificationRequest(DEVICE_ID, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> keywordService.addKeyword(new KeywordCreateRequest(DEVICE_ID, "장학금")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> loungeNotificationSettingService.changeSetting(DEVICE_ID, false))
                .isInstanceOf(BusinessException.class);
    }

    private Settings readSettings() {
        return new Settings(
                notificationService.hasUnread(DEVICE_ID),
                deviceService.isTurnOnPushNotifications(DEVICE_ID),
                keywordService.getKeywords(DEVICE_ID).size(),
                loungeNotificationSettingService.getSetting(DEVICE_ID).turnOn());
    }

    private record Settings(boolean hasUnread, boolean keywordNotification, int keywords, boolean loungeNotification) {
    }
}
