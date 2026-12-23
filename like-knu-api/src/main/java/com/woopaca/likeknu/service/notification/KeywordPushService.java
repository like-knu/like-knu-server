package com.woopaca.likeknu.service.notification;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.repository.KeywordRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Slf4j
@Service
public class KeywordPushService {

    private static final String KEYWORD_NOTIFICATION_TITLE = "새 공지가 올라왔어요";

    private final KeywordRepository keywordRepository;
    private final PushNotificationService pushNotificationService;
    private final TransactionTemplate newTransaction;

    public KeywordPushService(KeywordRepository keywordRepository,
                              PushNotificationService pushNotificationService,
                              PlatformTransactionManager transactionManager) {
        this.keywordRepository = keywordRepository;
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
        List<Device> matched = keywordRepository.findSubscribersMatching(
                announcement.getAnnouncementTitle(), announcement.getCampus());
        pushNotificationService.publish(
                PushNotification.ofTarget(
                        NotificationType.KEYWORD_MATCH,
                        KEYWORD_NOTIFICATION_TITLE,
                        announcement.getAnnouncementTitle(),
                        announcement.getAnnouncementUrl(),
                        announcement.getId()
                ),
                matched
        );
    }
}
