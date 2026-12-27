package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.controller.dto.notification.NotificationListResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceNotification;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;

@Transactional
@Service
public class NotificationService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int DEFAULT_NOTIFICATION_PAGE_SIZE = 100;
    private static final Period NOTIFICATION_RETENTION_PERIOD = Period.ofDays(30);

    private final DeviceRepository deviceRepository;
    private final NotificationRepository notificationRepository;
    private final DeviceNotificationRepository deviceNotificationRepository;

    public NotificationService(DeviceRepository deviceRepository,
                               NotificationRepository notificationRepository,
                               DeviceNotificationRepository deviceNotificationRepository) {
        this.deviceRepository = deviceRepository;
        this.notificationRepository = notificationRepository;
        this.deviceNotificationRepository = deviceNotificationRepository;
    }

    @Transactional(readOnly = true)
    public List<NotificationListResponse> getNotificationList(String deviceId, PageDto pageDto) {
        PageRequest pageRequest = PageRequest.of(pageDto.getCurrentPage() - 1, DEFAULT_NOTIFICATION_PAGE_SIZE,
                Sort.by(Sort.Order.desc("notification.notificationDate")));
        Device device = findDevice(deviceId);

        Page<DeviceNotification> deviceNotifications = deviceNotificationRepository
                .findVisibleByDevice(device, retentionStartDate(), LocalDateTime.now(SEOUL), pageRequest);
        pageDto.updateTotalPages(deviceNotifications.getTotalPages());
        pageDto.updateTotalElements(deviceNotifications.getTotalElements());
        return deviceNotifications.stream()
                .map(NotificationListResponse::of)
                .toList();
    }

    public void markAsRead(String deviceId, String notificationId) {
        Device device = findDevice(deviceId);
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new BusinessException(String.format("Notification not found! [%s]", notificationId)));
        DeviceNotification deviceNotification = deviceNotificationRepository
                .findByDeviceAndNotification(device, notification)
                .orElseThrow(() -> new BusinessException("이 알림에 접근할 수 없어요."));
        deviceNotification.markAsRead();
    }

    public void markAllAsRead(String deviceId) {
        Device device = findDevice(deviceId);
        deviceNotificationRepository.markAllAsReadByDevice(device);
    }

    /** 앱을 처음 켜면 기기를 등록하기 전에 조회할 수 있다. 받은 알림이 없으므로 false로 응답한다. */
    @Transactional(readOnly = true)
    public boolean hasUnread(String deviceId) {
        return deviceRepository.findById(deviceId)
                .map(device -> deviceNotificationRepository.existsVisibleUnreadByDevice(
                        device, retentionStartDate(), LocalDateTime.now(SEOUL)))
                .orElse(false);
    }

    private LocalDateTime retentionStartDate() {
        return LocalDate.now().minus(NOTIFICATION_RETENTION_PERIOD).atStartOfDay();
    }

    private Device findDevice(String deviceId) {
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("Device not found! [%s]", deviceId)));
    }
}
