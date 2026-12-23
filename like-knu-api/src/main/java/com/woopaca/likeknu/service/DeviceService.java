package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.device.request.CampusModificationRequest;
import com.woopaca.likeknu.controller.dto.device.request.ChangeNotificationRequest;
import com.woopaca.likeknu.controller.dto.device.request.DeviceRegistrationRequest;
import com.woopaca.likeknu.controller.dto.device.request.DeviceTokenRequest;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Transactional
@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public void registerDevice(DeviceRegistrationRequest deviceRequest) {
        String deviceId = deviceRequest.deviceId();
        Device device = deviceRepository.findById(deviceId)
                .orElseGet(deviceRequest::toEntity);

        releaseTokenFromOtherDevices(device, deviceRequest.expoPushToken());
        device.update(deviceRequest.platform(), deviceRequest.campus(), deviceRequest.themeColor(),
                deviceRequest.favoriteCafeteria(), deviceRequest.modelName(), deviceRequest.osVersion(),
                deviceRequest.appVersion(), deviceRequest.expoPushToken());
        deviceRepository.save(device);
    }

    public void modifyCampusByDeviceId(CampusModificationRequest campusModificationRequest) {
        String deviceId = campusModificationRequest.deviceId();
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("deviceId: %s does not exist.", deviceId)));

        try {
            Campus campus = Campus.valueOf(campusModificationRequest.campus());
            device.setCampus(campus);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException("Invalid campus");
        }
    }

    public void registerTokenByDevice(DeviceTokenRequest tokenRequest) {
        String deviceId = tokenRequest.deviceId();
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("Device not found! [%s]", deviceId)));
        releaseTokenFromOtherDevices(device, tokenRequest.token());
        device.updateExpoPushToken(tokenRequest.token());
    }

    /**
     * 앱을 다시 설치하면 기기 ID는 바뀌어도 푸시 토큰은 그대로일 수 있다. 예전 기기 ID에 토큰이 남으면
     * 앱에서 끌 수 없는 알림이 계속 가므로 비운다. 토큰은 앱을 켤 때마다 오므로 바뀐 경우에만 실행한다.
     */
    private void releaseTokenFromOtherDevices(Device device, String token) {
        if (StringUtils.hasText(token) && !token.equals(device.getExpoPushToken())) {
            deviceRepository.clearExpoPushTokenOfOtherDevices(token, device.getId());
        }
    }

    @Transactional(readOnly = true)
    public boolean isTurnOnPushNotifications(String deviceId) {
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("Device not found! [%s]", deviceId)));
        return device.isTurnOnNotification();
    }

    public void changeDeviceNotifications(ChangeNotificationRequest request) {
        String deviceId = request.deviceId();
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("Device not found! [%s]", deviceId)));

        device.updateNotification(request.notification());
    }
}
