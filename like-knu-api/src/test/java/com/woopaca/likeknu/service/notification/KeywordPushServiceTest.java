package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.controller.dto.notification.NotificationListResponse;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Keyword;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.service.NotificationService;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@RecordApplicationEvents
@DataJpaTest
@Import({KeywordPushService.class, PushNotificationService.class, NotificationService.class})
class KeywordPushServiceTest {

    @Autowired
    private KeywordPushService keywordPushService;
    @Autowired
    private NotificationService notificationService;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ApplicationEvents events;

    /** 공지마다 새 트랜잭션에서 처리하므로 테스트 데이터를 커밋하고, 끝나면 직접 지운다. */
    @AfterEach
    void tearDown() {
        if (TestTransaction.isActive()) {
            TestTransaction.end();
        }
        TestTransaction.start();
        TestTransaction.flagForCommit();
        List.of("DeviceNotification", "Notification", "Keyword", "Announcement", "Device")
                .forEach(entity -> entityManager.getEntityManager()
                        .createQuery("DELETE FROM " + entity).executeUpdate());
        TestTransaction.end();
    }

    @Test
    @DisplayName("키워드 알림을 켠 기기에만 공지 ID와 함께 보내고, 토큰이 없으면 내역에만 남긴다")
    void sendsToSubscribersWithTargetId() {
        saveDevice("on", "token-on", true);
        saveDevice("off", "token-off", false);
        saveDevice("no-token", null, true);
        Announcement announcement = entityManager.persistAndFlush(announcement("https://knu/1"));
        commit();

        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(announcement)));

        List<ExpoPushMessage> messages = events.stream(PushDispatchEvent.class)
                .flatMap(event -> event.messages().stream())
                .toList();
        assertThat(messages).extracting(ExpoPushMessage::to).containsExactly("token-on");
        assertThat(messages.get(0).data())
                .containsEntry("type", NotificationType.KEYWORD_MATCH.name())
                .containsEntry("url", "https://knu/1")
                .containsEntry("targetId", announcement.getId())
                .containsKey("notificationId");

        assertThat(notificationService.getNotificationList("on", PageDto.of(1))).singleElement()
                .satisfies(notification -> assertThat(notification.targetId()).isEqualTo(announcement.getId()));
        assertThat(notificationService.getNotificationList("no-token", PageDto.of(1))).hasSize(1);
        assertThat(notificationService.getNotificationList("off", PageDto.of(1))).isEmpty();
    }

    @Test
    @DisplayName("한 공지의 알림을 저장하지 못해도 나머지 공지는 알린다")
    void isolatesFailurePerAnnouncement() {
        saveDevice("on", "token-on", true);
        commit();
        Announcement first = announcement("https://knu/1");
        Announcement tooLongUrl = announcement("https://knu/" + "a".repeat(300));
        Announcement last = announcement("https://knu/2");

        keywordPushService.onNewAnnouncementsSaved(
                new NewAnnouncementsSavedEvent(List.of(first, tooLongUrl, last)));

        assertThat(notificationService.getNotificationList("on", PageDto.of(1)))
                .extracting(NotificationListResponse::targetId)
                .containsExactlyInAnyOrder(first.getId(), last.getId());
    }

    private static void commit() {
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    private static Announcement announcement(String url) {
        return Announcement.builder()
                .announcementTitle("[장학] 국가장학금 신청 안내")
                .announcementUrl(url)
                .announcementDate(LocalDate.now())
                .campus(Campus.ALL)
                .category(Category.STUDENT_NEWS)
                .tag(Tag.SCHOLARSHIP)
                .build();
    }

    private void saveDevice(String id, String token, boolean turnOn) {
        Device device = Device.builder()
                .id(id)
                .campus(Campus.CHEONAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken(token)
                .build();
        device.updateNotification(turnOn);
        entityManager.persist(device);
        Keyword keyword = Keyword.of(device, "장학금");
        ReflectionTestUtils.setField(keyword, "createdAt", LocalDateTime.now());
        entityManager.persist(keyword);
    }
}
