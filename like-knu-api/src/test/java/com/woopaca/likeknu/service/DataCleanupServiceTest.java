package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeReactionType;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.LoungeVoteChoice;
import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceNotification;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.entity.LoungeReaction;
import com.woopaca.likeknu.entity.LoungeReply;
import com.woopaca.likeknu.entity.LoungeReport;
import com.woopaca.likeknu.entity.LoungeVote;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.entity.Suggestion;
import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(DataCleanupService.class)
class DataCleanupServiceTest {

    @Autowired
    private DataCleanupService cleanupService;
    @Autowired
    private TestEntityManager entityManager;

    @DisplayName("1년이 지난 글과 거기에 달린 답글, 반응, 신고, 답글 알림을 지운다")
    @Test
    void should_deleteExpiredLounge() {
        LocalDateTime expired = LocalDateTime.now().minusYears(1).minusDays(1);
        LocalDateTime recent = LocalDateTime.now().minusYears(1).plusDays(2);
        LoungeRecords old = persistLounge(expired);
        LoungeRecords kept = persistLounge(recent);
        Notification otherType = persistNotification(NotificationType.KEYWORD_MATCH, expired);

        LoungeVote oldVote = persistVote("old-voter", expired);
        LoungeVote keptVote = persistVote("recent-voter", recent);

        cleanupService.deleteExpiredLounge();

        assertThat(old.exists()).containsOnly(false);
        assertThat(kept.exists()).containsOnly(true);
        assertThat(entityManager.find(Notification.class, otherType.getId())).isNotNull();
        assertThat(entityManager.find(LoungeVote.class, oldVote.getId())).isNull();
        assertThat(entityManager.find(LoungeVote.class, keptVote.getId())).isNotNull();
    }

    @DisplayName("마지막 이용일부터 3년이 지난 기기와 3년이 지난 문의, 닉네임 신고를 지운다")
    @Test
    void should_deleteExpiredDevices() {
        LocalDateTime expired = LocalDateTime.now().minusYears(3).minusDays(1);
        LocalDateTime recent = LocalDateTime.now().minusYears(3).plusDays(1);
        Device unused = persistDevice("unused", expired, expired);
        Device neverVisited = persistDevice("never-visited", expired, null);
        Device returned = persistDevice("returned", expired, recent);
        Suggestion oldSuggestion = entityManager.persist(new Suggestion("문의", expired, null));
        Suggestion newSuggestion = entityManager.persist(new Suggestion("문의", recent, returned));
        TrayStackingNicknameReport oldReport = entityManager.persist(
                new TrayStackingNicknameReport("returned", "닉네임", "unused", expired));

        cleanupService.deleteExpiredDevices();

        assertThat(entityManager.find(Device.class, unused.getId())).isNull();
        assertThat(entityManager.find(Device.class, neverVisited.getId())).isNull();
        assertThat(entityManager.find(Device.class, returned.getId())).isNotNull();
        assertThat(entityManager.find(Suggestion.class, oldSuggestion.getId())).isNull();
        assertThat(entityManager.find(Suggestion.class, newSuggestion.getId())).isNotNull();
        assertThat(entityManager.find(TrayStackingNicknameReport.class, oldReport.getId())).isNull();
    }

    private Device persistDevice(String id, LocalDateTime registeredAt, LocalDateTime lastVisitedAt) {
        Device device = Device.builder().id(id).campus(Campus.CHEONAN).registeredAt(registeredAt).build();
        ReflectionTestUtils.setField(device, "lastVisitedAt", lastVisitedAt);
        return entityManager.persist(device);
    }

    private Notification persistNotification(NotificationType type, LocalDateTime date) {
        return entityManager.persist(Notification.builder().type(type).notificationTitle("제목")
                .notificationBody("내용").notificationDate(date).notificationUrl("").build());
    }

    private LoungeRecords persistLounge(LocalDateTime createdAt) {
        LoungePost post = entityManager.persist(LoungePost.builder().deviceId("device").campus(Campus.CHEONAN)
                .nickname("닉네임").authorToken("token").content("글").createdAt(createdAt).build());
        // 글이 보이는 24시간 안에 단 답글은 글보다 늦게 쓰였어도 글과 함께 지운다.
        LoungeReply reply = entityManager.persist(LoungeReply.builder().postId(post.getId()).deviceId("device")
                .campus(Campus.CHEONAN).nickname("닉네임").authorToken("token").content("답글")
                .createdAt(createdAt.plusHours(23)).build());
        LoungeReaction reaction = entityManager.persist(LoungeReaction.builder().postId(post.getId())
                .deviceId("device").reactionType(LoungeReactionType.LIKE).createdAt(createdAt).build());
        LoungeReport postReport = persistReport(LoungeReportTargetType.POST, post.getId());
        LoungeReport replyReport = persistReport(LoungeReportTargetType.REPLY, reply.getId());
        Notification notification = persistNotification(NotificationType.LOUNGE_REPLY, createdAt);
        Device device = persistDevice("device-" + post.getId(), createdAt, createdAt);
        entityManager.persist(DeviceNotification.of(device, notification));
        return new LoungeRecords(post, reply, reaction, postReport, replyReport, notification);
    }

    private LoungeVote persistVote(String deviceId, LocalDateTime createdAt) {
        return entityManager.persist(LoungeVote.builder().questionId(1L).deviceId(deviceId)
                .campus(Campus.CHEONAN).choice(LoungeVoteChoice.A).createdAt(createdAt).build());
    }

    private LoungeReport persistReport(LoungeReportTargetType targetType, Long targetId) {
        return entityManager.persist(LoungeReport.builder().targetType(targetType).targetId(targetId)
                .reporterDeviceId("reporter").reason("사유").createdAt(LocalDateTime.now()).build());
    }

    private class LoungeRecords {

        private final Object[] records;

        private LoungeRecords(Object... records) {
            this.records = records;
        }

        private List<Boolean> exists() {
            return Arrays.stream(records)
                    .map(record -> entityManager.find(record.getClass(), ReflectionTestUtils.getField(record, "id")))
                    .map(Objects::nonNull)
                    .toList();
        }
    }
}
