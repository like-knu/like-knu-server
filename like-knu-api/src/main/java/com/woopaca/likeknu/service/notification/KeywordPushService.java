package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Keyword;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.repository.DeviceDepartmentRepository;
import com.woopaca.likeknu.repository.KeywordRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
public class KeywordPushService {

    private static final String KEYWORD_NOTIFICATION_TITLE = "새 공지가 올라왔어요";
    private static final String DEPARTMENT_NOTIFICATION_TITLE = "%s에 새 공지가 올라왔어요";

    private final KeywordRepository keywordRepository;
    private final DeviceDepartmentRepository deviceDepartmentRepository;
    private final AnnouncementDuplicateFinder duplicateFinder;
    private final PushNotificationService pushNotificationService;
    private final TransactionTemplate newTransaction;

    public KeywordPushService(KeywordRepository keywordRepository,
                              DeviceDepartmentRepository deviceDepartmentRepository,
                              AnnouncementDuplicateFinder duplicateFinder,
                              PushNotificationService pushNotificationService,
                              PlatformTransactionManager transactionManager) {
        this.keywordRepository = keywordRepository;
        this.deviceDepartmentRepository = deviceDepartmentRepository;
        this.duplicateFinder = duplicateFinder;
        this.pushNotificationService = pushNotificationService;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 한 공지에서 실패해도 나머지 공지의 알림은 저장되고 발송되도록 공지마다 트랜잭션을 나눈다.
     */
    @TransactionalEventListener
    public void onNewAnnouncementsSaved(NewAnnouncementsSavedEvent event) {
        for (Announcement announcement : event.announcements()) {
            try {
                newTransaction.executeWithoutResult(status -> publish(announcement));
            } catch (Exception e) {
                log.error("[KeywordPushService] 키워드 푸시 처리 실패. announcementId: {}",
                        announcement.getId(), e);
            }
        }
    }

    private void publish(Announcement announcement) {
        if (announcement.getDepartment() != null) {
            publishDepartment(announcement, announcement.getDepartment());
            return;
        }
        List<Keyword> keywords = keywordRepository.findAllMatching(
                announcement.getAnnouncementTitle(), announcement.getCampus());
        List<Device> matched = devicesOf(keywords);
        Set<String> notified = findNotified(matched, announcement, Set.of(NotificationType.DEPARTMENT));
        sendKeyword(announcement, exclude(matched, notified), keywords);
    }

    /**
     * 학과 알림과 키워드 알림에 모두 해당해도 한 번만 보낸다. 학생소식에서 같은 공지를 이미 받았으면 보내지 않는다.
     */
    private void publishDepartment(Announcement announcement, Department department) {
        List<Device> subscribers = deviceDepartmentRepository.findSubscribers(department.getId());
        Set<String> subscriberIds = subscribers.stream().map(Device::getId).collect(Collectors.toSet());
        List<Keyword> keywords = keywordRepository.findAllDepartmentMatching(
                announcement.getAnnouncementTitle(), department.getId());
        List<Device> matched = exclude(devicesOf(keywords), subscriberIds);

        Set<String> notified = findNotified(
                Stream.concat(subscribers.stream(), matched.stream()).toList(),
                announcement, Set.of(NotificationType.KEYWORD_MATCH, NotificationType.DEPARTMENT));
        String title = String.format(DEPARTMENT_NOTIFICATION_TITLE, department.getName());
        pushNotificationService.publish(
                notificationOf(NotificationType.DEPARTMENT, title, announcement), exclude(subscribers, notified));
        sendKeyword(announcement, exclude(matched, notified), keywords);
    }

    private Set<String> findNotified(List<Device> recipients, Announcement announcement, Set<NotificationType> types) {
        return recipients.isEmpty()
                ? Set.of()
                : duplicateFinder.findNotifiedDeviceIds(announcement.getAnnouncementTitle(), types);
    }

    private static List<Device> exclude(List<Device> devices, Set<String> excludedIds) {
        return devices.stream()
                .filter(device -> !excludedIds.contains(device.getId()))
                .toList();
    }

    private static List<Device> devicesOf(List<Keyword> keywords) {
        return keywords.stream().map(Keyword::getDevice).distinct().toList();
    }

    /** 나중에 키워드를 지워도 이유를 알 수 있도록, 제목에 넣을 키워드는 보낼 때 정한다. */
    private void sendKeyword(Announcement announcement, List<Device> recipients, List<Keyword> keywords) {
        Map<String, String> titles = keywords.stream().collect(Collectors.groupingBy(
                keyword -> keyword.getDevice().getId(),
                Collectors.collectingAndThen(
                        Collectors.mapping(Keyword::getKeyword, Collectors.toList()), KeywordNotificationTitle::of)));
        pushNotificationService.publish(
                notificationOf(NotificationType.KEYWORD_MATCH, KEYWORD_NOTIFICATION_TITLE, announcement),
                recipients, titles);
    }

    private static PushNotification notificationOf(NotificationType type, String title, Announcement announcement) {
        return PushNotification.ofTarget(type, title, announcement.getAnnouncementTitle(),
                announcement.getAnnouncementUrl(), announcement.getId());
    }
}
