package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.controller.dto.notification.NotificationListResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeReply;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.LoungeBlockRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.service.LoungeService;
import com.woopaca.likeknu.service.NotificationService;
import com.woopaca.likeknu.service.lounge.event.LoungeReplyCreatedEvent;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.AopTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RecordApplicationEvents
@DataJpaTest
@Import({AdminLinks.class, LoungeReplyPushService.class, LoungeNotificationSettingService.class, PushNotificationService.class,
        NotificationService.class, LoungeService.class, LoungeContentValidator.class, LoungeQuestionSelector.class,
        LoungeVoteService.class})
class LoungeReplyPushServiceTest {

    private static final String AUTHOR = "author";
    private static final String FIRST = "first";
    private static final String SECOND = "second";

    @Autowired
    private LoungeReplyPushService loungeReplyPushService;
    @Autowired
    private LoungeNotificationSettingService settingService;
    @Autowired
    private LoungeService loungeService;
    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private LoungeBlockRepository loungeBlockRepository;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ApplicationEvents events;
    @MockitoBean
    private SlackClient slackClient;

    private LoungePost post;

    @BeforeEach
    void setUp() {
        List.of(AUTHOR, FIRST, SECOND).forEach(id -> entityManager.persist(Device.builder()
                .id(id)
                .campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken("token-" + id)
                .build()));
        post = entityManager.persist(LoungePost.builder()
                .deviceId(AUTHOR)
                .campus(Campus.SINGWAN)
                .nickname("글쓴이")
                .authorToken(LoungeIdentityGenerator.generateAuthorToken(AUTHOR))
                .content("학식 어때요?")
                .createdAt(LocalDateTime.now())
                .build());
    }

    @Test
    @DisplayName("글쓴이와 먼저 답글을 남긴 사람에게 알리고 답글을 쓴 사람은 제외한다")
    void notifiesAuthorAndParticipants() {
        reply(FIRST, "맛있어요");
        assertThat(sent()).extracting(ExpoPushMessage::to).containsExactly("token-author");
        assertThat(sent().get(0).title()).isEqualTo("내 글에 새 답글이 달렸어요");
        assertThat(sent().get(0).body()).isEqualTo("닉네임-first: 맛있어요");

        LoungeReply second = reply(SECOND, "저도요");
        List<NotificationListResponse> received = notifications(FIRST);
        assertThat(received).singleElement().satisfies(notification -> {
            assertThat(notification.notificationTitle()).isEqualTo("내가 답글을 남긴 글에 새 답글이 달렸어요");
            assertThat(notification.targetId()).isEqualTo(second.getId().toString());
        });
        assertThat(notifications(SECOND)).isEmpty();
    }

    @Test
    @DisplayName("글쓴이가 답글을 남기면 참여한 사람에게 글쓴이의 답글이라고 알린다")
    void notifiesParticipantsOfAuthorReply() {
        reply(FIRST, "맛있어요");
        reply(AUTHOR, "고마워요");

        assertThat(notifications(FIRST)).extracting(NotificationListResponse::notificationTitle)
                .containsExactly("글쓴이가 새 답글을 남겼어요");
        assertThat(notifications(AUTHOR)).hasSize(1);
    }

    @Test
    @DisplayName("같은 글의 답글이 몰리면 10분 동안 푸시는 한 번만 보내고 내역에는 모두 남긴다")
    void pushesOncePerInterval() {
        reply(FIRST, "하나");
        reply(FIRST, "둘");
        assertThat(sentTo(AUTHOR)).isEqualTo(1);
        assertThat(notifications(AUTHOR)).hasSize(2);

        // 내역에만 남긴 알림은 간격을 다시 늘리지 않는다.
        entityManager.getEntityManager()
                .createQuery("UPDATE Notification n SET n.notificationDate = :past WHERE n.notificationBody LIKE '%하나'")
                .setParameter("past", LocalDateTime.now().minusMinutes(11))
                .executeUpdate();
        entityManager.clear();
        reply(FIRST, "셋");
        assertThat(sentTo(AUTHOR)).isEqualTo(2);
    }

    @Test
    @DisplayName("라운지 알림을 끄거나 답글을 쓴 사람을 차단하면 알리지 않는다")
    void respectsSettingAndBlock() {
        assertThat(settingService.getSetting(AUTHOR).turnOn()).isTrue();
        settingService.changeSetting(AUTHOR, false);
        reply(FIRST, "꺼진 알림");
        assertThat(notifications(AUTHOR)).isEmpty();

        settingService.changeSetting(AUTHOR, true);
        String token = LoungeIdentityGenerator.generateAuthorToken(FIRST);
        settingService.replaceBlockedAuthors(AUTHOR, List.of(token));
        settingService.replaceBlockedAuthors(AUTHOR, List.of(token, token));
        assertThat(loungeBlockRepository.findAllByDeviceId(AUTHOR)).hasSize(1);
        reply(FIRST, "차단된 답글");
        assertThat(notifications(AUTHOR)).isEmpty();
        assertThat(sent()).isEmpty();

        reply(SECOND, "다른 사람 답글");
        assertThat(notifications(AUTHOR)).hasSize(1);

        assertThatThrownBy(() -> settingService.replaceBlockedAuthors(AUTHOR, List.of("잘못된 값")))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> settingService.replaceBlockedAuthors("unknown", List.of(token)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("차단을 풀면 그 작성자의 답글 알림을 다시 받고, 계속 차단한 작성자는 그대로 남는다")
    void replacesBlockedAuthors() {
        String first = LoungeIdentityGenerator.generateAuthorToken(FIRST);
        String second = LoungeIdentityGenerator.generateAuthorToken(SECOND);
        settingService.replaceBlockedAuthors(AUTHOR, List.of(first, second));

        settingService.replaceBlockedAuthors(AUTHOR, List.of(second));
        assertThat(loungeBlockRepository.findAllByDeviceId(AUTHOR)).singleElement()
                .satisfies(it -> assertThat(it.getAuthorToken()).isEqualTo(second));
        reply(SECOND, "아직 차단된 답글");
        assertThat(notifications(AUTHOR)).isEmpty();
        reply(FIRST, "차단이 풀린 답글");
        assertThat(notifications(AUTHOR)).hasSize(1);

        settingService.replaceBlockedAuthors(AUTHOR, List.of());
        assertThat(loungeBlockRepository.findAllByDeviceId(AUTHOR)).isEmpty();
    }

    @Test
    @DisplayName("답글이나 글이 삭제되거나 신고로 숨겨지면 알림 내역에서도 지운다")
    void removesNotificationsOfDeletedContent() {
        LoungeReply deleted = reply(FIRST, "지울 답글");
        LoungeReply hidden = reply(SECOND, "숨겨질 답글");
        reply(SECOND, "남는 답글");
        assertThat(notifications(AUTHOR)).hasSize(3);

        loungeService.deleteReply(deleted.getId(), FIRST);
        for (int i = 0; i < LoungeReply.AUTO_HIDE_REPORT_THRESHOLD; i++) {
            entityManager.persist(Device.builder().id("reporter-" + i).campus(Campus.SINGWAN)
                    .registeredAt(LocalDateTime.now()).build());
            loungeService.reportContent("reporter-" + i, LoungeReportTargetType.REPLY, hidden.getId(), "기타");
        }
        entityManager.flush();
        entityManager.clear();
        assertThat(notifications(AUTHOR)).singleElement()
                .satisfies(it -> assertThat(it.notificationBody()).endsWith("남는 답글"));

        loungeService.deletePost(post.getId(), AUTHOR);
        assertThat(notificationRepository.count()).isZero();
    }

    @Test
    @DisplayName("글이 라운지에서 사라질 시간이 지나면 알림 내역과 안 읽음 표시에서 빠진다")
    void hidesNotificationsAfterPostExpires() {
        reply(FIRST, "곧 사라질 답글");
        assertThat(notifications(AUTHOR)).hasSize(1);
        assertThat(notificationService.hasUnread(AUTHOR)).isTrue();
        assertThat(notificationRepository.findAll()).singleElement()
                .satisfies(it -> assertThat(it.getExpiresAt()).isEqualTo(post.getCreatedAt().plusHours(24)));

        entityManager.getEntityManager()
                .createQuery("UPDATE Notification n SET n.expiresAt = :past")
                .setParameter("past", LocalDateTime.now().minusDays(1))
                .executeUpdate();
        entityManager.clear();

        assertThat(notifications(AUTHOR)).isEmpty();
        assertThat(notificationService.hasUnread(AUTHOR)).isFalse();
    }

    private LoungeReply reply(String deviceId, String content) {
        LoungeReply reply = entityManager.persistAndFlush(LoungeReply.builder()
                .postId(post.getId())
                .deviceId(deviceId)
                .campus(Campus.SINGWAN)
                .nickname("닉네임-" + deviceId)
                .authorToken(LoungeIdentityGenerator.generateAuthorToken(deviceId))
                .content(content)
                .createdAt(LocalDateTime.now())
                .build());
        // 비동기, 새 트랜잭션을 거치지 않고 테스트 데이터를 바로 볼 수 있게 호출한다.
        LoungeReplyPushService target = AopTestUtils.getTargetObject(loungeReplyPushService);
        target.onReplyCreated(new LoungeReplyCreatedEvent(post.getId(), reply.getId()));
        return reply;
    }

    private List<NotificationListResponse> notifications(String deviceId) {
        return notificationService.getNotificationList(deviceId, PageDto.of(1));
    }

    private List<ExpoPushMessage> sent() {
        return events.stream(PushDispatchEvent.class).flatMap(event -> event.messages().stream()).toList();
    }

    private long sentTo(String deviceId) {
        return sent().stream().filter(message -> message.to().equals("token-" + deviceId)).count();
    }
}
