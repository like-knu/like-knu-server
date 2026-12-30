package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.controller.dto.notification.NotificationListResponse;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceDepartment;
import com.woopaca.likeknu.entity.Keyword;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.service.NotificationService;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@RecordApplicationEvents
@DataJpaTest
@Import({KeywordPushService.class, AnnouncementDuplicateFinder.class, PushNotificationService.class, NotificationService.class})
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
        List.of("DeviceNotification", "Notification", "DeviceDepartment", "Keyword", "Announcement", "Department", "Device")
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
    @DisplayName("기기마다 걸린 키워드를 푸시와 내역의 제목에 넣고, 키워드를 지워도 내역의 제목은 그대로 둔다")
    void showsMatchedKeywordsPerDevice() {
        saveDevice("one", "token-one", true);
        saveKeyword(saveDevice("two", "token-two", true), "신청");
        saveKeyword(saveDevice("overlap", "token-overlap", true), "장학");
        saveKeyword(saveDevice("unmatched", "token-unmatched", true), "토익");
        Announcement announcement = entityManager.persistAndFlush(announcement("https://knu/1"));
        commit();

        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(announcement)));
        TestTransaction.start();
        entityManager.getEntityManager().createQuery("DELETE FROM Keyword").executeUpdate();
        commit();

        String single = "'장학금' 키워드 공지가 올라왔어요";
        Map<String, String> expected = Map.of("one", single, "two", "'장학금', '신청' 키워드 공지가 올라왔어요",
                "overlap", single, "unmatched", single);
        assertThat(events.stream(PushDispatchEvent.class).flatMap(event -> event.messages().stream()))
                .hasSize(4)
                .allSatisfy(message -> assertThat(message.title())
                        .isEqualTo(expected.get(message.to().substring("token-".length()))));
        expected.forEach((deviceId, title) ->
                assertThat(notificationService.getNotificationList(deviceId, PageDto.of(1))).singleElement()
                        .satisfies(notification -> assertThat(notification.notificationTitle()).isEqualTo(title)));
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

    @Test
    @DisplayName("학과 공지는 그 학과를 고른 기기에만 보내고, 키워드에도 해당하면 학과 알림으로 한 번만 보낸다")
    void sendsDepartmentAnnouncementOnce() {
        Department computer = saveDepartment("컴퓨터공학과");
        Department business = saveDepartment("경영학과");
        selectDepartment(saveDevice("both", "token-both", true), computer, true);
        selectDepartment(saveDevice("keyword-only", "token-keyword", true), computer, false);
        selectDepartment(saveDevice("department-only", "token-department", false), computer, true);
        selectDepartment(saveDevice("other", "token-other", true), business, true);
        saveDevice("none", "token-none", true);
        Announcement announcement = entityManager.persistAndFlush(announcement("https://computer/1", computer));
        commit();

        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(announcement)));

        assertThat(notificationService.getNotificationList("both", PageDto.of(1))).singleElement()
                .satisfies(notification -> {
                    assertThat(notification.type()).isEqualTo(NotificationType.DEPARTMENT);
                    assertThat(notification.notificationTitle()).isEqualTo("컴퓨터공학과에 새 공지가 올라왔어요");
                });
        assertThat(notificationService.getNotificationList("keyword-only", PageDto.of(1))).singleElement()
                .satisfies(notification -> {
                    assertThat(notification.type()).isEqualTo(NotificationType.KEYWORD_MATCH);
                    assertThat(notification.notificationTitle()).isEqualTo("'장학금' 키워드 공지가 올라왔어요");
                });
        assertThat(notificationService.getNotificationList("department-only", PageDto.of(1))).singleElement()
                .satisfies(notification -> assertThat(notification.type()).isEqualTo(NotificationType.DEPARTMENT));
        assertThat(notificationService.getNotificationList("other", PageDto.of(1))).isEmpty();
        assertThat(notificationService.getNotificationList("none", PageDto.of(1))).isEmpty();
    }

    @Test
    @DisplayName("학생소식과 학과 게시판에 같은 공지가 올라오면 어느 쪽이 먼저여도 한 번만 보낸다")
    void sendsSameAnnouncementOnce() {
        Department computer = saveDepartment("컴퓨터공학과");
        selectDepartment(saveDevice("both", "token-both", true), computer, true);
        selectDepartment(saveDevice("department-only", "token-department", false), computer, true);
        Announcement studentNews = entityManager.persistAndFlush(announcement("https://knu/1"));
        Announcement department = entityManager.persistAndFlush(announcement("https://computer/1", computer));
        Announcement studentNewsAgain = entityManager.persistAndFlush(announcement("https://knu/2"));
        commit();

        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(studentNews)));
        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(department)));
        assertThat(notificationService.getNotificationList("both", PageDto.of(1)))
                .extracting(NotificationListResponse::targetId).containsExactly(studentNews.getId());
        assertThat(notificationService.getNotificationList("department-only", PageDto.of(1)))
                .extracting(NotificationListResponse::targetId).containsExactly(department.getId());

        turnOnKeyword("department-only");
        keywordPushService.onNewAnnouncementsSaved(new NewAnnouncementsSavedEvent(List.of(studentNewsAgain)));
        assertThat(notificationService.getNotificationList("department-only", PageDto.of(1))).hasSize(1);
    }

    private void turnOnKeyword(String deviceId) {
        TestTransaction.start();
        entityManager.find(Device.class, deviceId).updateNotification(true);
        commit();
    }

    private Department saveDepartment(String name) {
        return entityManager.persist(Department.builder()
                .name(name)
                .college("대학")
                .homepageUrl("https://home")
                .collecting(true)
                .build());
    }

    private void selectDepartment(Device device, Department department, boolean notification) {
        entityManager.persist(new DeviceDepartment(device, department, notification));
    }

    private static void commit() {
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    private static Announcement announcement(String url) {
        return announcement(url, null);
    }

    private static Announcement announcement(String url, Department department) {
        return Announcement.builder()
                .announcementTitle("[장학] 국가장학금 신청 안내")
                .announcementUrl(url)
                .announcementDate(LocalDate.now())
                .campus(Campus.ALL)
                .category(department == null ? Category.STUDENT_NEWS : Category.DEPARTMENT)
                .department(department)
                .tag(Tag.SCHOLARSHIP)
                .build();
    }

    private Device saveDevice(String id, String token, boolean turnOn) {
        Device device = Device.builder()
                .id(id)
                .campus(Campus.CHEONAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken(token)
                .build();
        device.updateNotification(turnOn);
        entityManager.persist(device);
        saveKeyword(device, "장학금");
        return device;
    }

    private void saveKeyword(Device device, String value) {
        Keyword keyword = Keyword.of(device, value);
        ReflectionTestUtils.setField(keyword, "createdAt", LocalDateTime.now());
        entityManager.persist(keyword);
    }
}
