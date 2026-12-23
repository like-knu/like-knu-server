package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.device.request.DeviceRegistrationRequest;
import com.woopaca.likeknu.controller.dto.device.request.DeviceTokenRequest;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.repository.DeviceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(DeviceService.class)
class DeviceServiceTest {

    private static final String TOKEN = "ExponentPushToken[same]";
    private static final String OTHER_TOKEN = "ExponentPushToken[other]";

    @Autowired
    private DeviceService deviceService;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private TestEntityManager entityManager;

    @DisplayName("토큰을 등록하면 같은 토큰을 가진 다른 기기의 토큰만 비운다")
    @Test
    void registerTokenReleasesOtherDevices() {
        saveDevice("old", TOKEN);
        saveDevice("unrelated", OTHER_TOKEN);
        saveDevice("new", null);

        deviceService.registerTokenByDevice(new DeviceTokenRequest("new", TOKEN));

        assertThat(tokenOf("new")).isEqualTo(TOKEN);
        assertThat(tokenOf("old")).isNull();
        assertThat(tokenOf("unrelated")).isEqualTo(OTHER_TOKEN);
    }

    @DisplayName("기기를 등록할 때 토큰이 함께 오면 다른 기기의 같은 토큰을 비운다")
    @Test
    void registerDeviceReleasesOtherDevices() {
        saveDevice("old", TOKEN);

        deviceService.registerDevice(registration("new", TOKEN));

        assertThat(tokenOf("new")).isEqualTo(TOKEN);
        assertThat(tokenOf("old")).isNull();
    }

    @DisplayName("기기를 등록할 때 토큰이 없으면 저장된 토큰을 그대로 둔다")
    @Test
    void registerDeviceWithoutTokenKeepsTokens() {
        saveDevice("device", TOKEN);
        saveDevice("unrelated", OTHER_TOKEN);

        deviceService.registerDevice(registration("device", null));

        assertThat(tokenOf("device")).isEqualTo(TOKEN);
        assertThat(tokenOf("unrelated")).isEqualTo(OTHER_TOKEN);
    }

    @DisplayName("이미 등록된 토큰을 다시 보내면 다른 기기를 확인하지 않는다")
    @Test
    void sameTokenSkipsRelease() {
        saveDevice("old", TOKEN);
        saveDevice("current", TOKEN);

        deviceService.registerTokenByDevice(new DeviceTokenRequest("current", TOKEN));

        assertThat(tokenOf("current")).isEqualTo(TOKEN);
        assertThat(tokenOf("old")).isEqualTo(TOKEN);
    }

    private DeviceRegistrationRequest registration(String deviceId, String token) {
        return new DeviceRegistrationRequest(deviceId, "ios", null, null, null, Campus.SINGWAN, null, null, token);
    }

    private void saveDevice(String id, String token) {
        entityManager.persistAndFlush(Device.builder()
                .id(id)
                .campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken(token)
                .build());
    }

    private String tokenOf(String deviceId) {
        entityManager.flush();
        entityManager.clear();
        return deviceRepository.findById(deviceId).orElseThrow().getExpoPushToken();
    }
}
