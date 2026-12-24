package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 학생소식과 학과 게시판에 같은 공지가 올라왔을 때 이미 알림을 받은 기기를 찾는다.
 */
@Component
@RequiredArgsConstructor
public class AnnouncementDuplicateFinder {

    private static final int COMPARED_DAYS = 14;

    private final NotificationRepository notificationRepository;
    private final DeviceNotificationRepository deviceNotificationRepository;

    public Set<String> findNotifiedDeviceIds(String title, Collection<NotificationType> types) {
        List<String> sameNotificationIds = notificationRepository
                .findAllByTypeInAndNotificationDateAfter(types, LocalDateTime.now().minusDays(COMPARED_DAYS))
                .stream()
                .filter(notification -> AnnouncementTitles.isSame(title, notification.getNotificationBody()))
                .map(Notification::getId)
                .toList();
        return sameNotificationIds.isEmpty()
                ? Set.of()
                : deviceNotificationRepository.findDeviceIdsByNotificationIds(sameNotificationIds);
    }
}
