package com.woopaca.likeknu.service;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.DeviceNotificationRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeReactionRepository;
import com.woopaca.likeknu.repository.LoungeReplyRepository;
import com.woopaca.likeknu.repository.LoungeReportRepository;
import com.woopaca.likeknu.repository.LoungeVoteRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.repository.SuggestionRepository;
import com.woopaca.likeknu.repository.TrayStackingNicknameReportRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 개인정보처리방침에 적은 보관 기간이 지난 정보를 지운다. 기간을 바꾸면 처리방침도 함께 고친다.
 * 챗봇 대화는 {@link com.woopaca.likeknu.service.chat.ChatCleanupService}가 지운다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataCleanupService {

    private static final int LOUNGE_RETENTION_YEARS = 1;
    private static final int DEVICE_RETENTION_YEARS = 3;

    private final LoungePostRepository loungePostRepository;
    private final LoungeReplyRepository loungeReplyRepository;
    private final LoungeReactionRepository loungeReactionRepository;
    private final LoungeReportRepository loungeReportRepository;
    private final LoungeVoteRepository loungeVoteRepository;
    private final NotificationRepository notificationRepository;
    private final DeviceNotificationRepository deviceNotificationRepository;
    private final DeviceRepository deviceRepository;
    private final SuggestionRepository suggestionRepository;
    private final DataReportRepository dataReportRepository;
    private final TrayStackingNicknameReportRepository nicknameReportRepository;

    @Transactional
    @Scheduled(cron = "0 10 4 * * *", zone = "Asia/Seoul")
    public void deleteExpiredLounge() {
        LocalDateTime before = LocalDateTime.now().minusYears(LOUNGE_RETENTION_YEARS);
        // 답글과 반응은 글의 작성일을 기준으로 지우므로 글보다 먼저 지운다.
        loungeReactionRepository.deleteByPostCreatedAtBefore(before);
        int replies = loungeReplyRepository.deleteByPostCreatedAtBefore(before);
        int posts = loungePostRepository.deleteByCreatedAtBefore(before);
        int reports = loungeReportRepository.deleteWithoutTarget();
        int votes = loungeVoteRepository.deleteByVoteDateBefore(before.toLocalDate());
        // 답글 알림에는 답글 내용이 그대로 들어 있다.
        deviceNotificationRepository.deleteByTypeAndDateBefore(NotificationType.LOUNGE_REPLY, before);
        int notifications = notificationRepository.deleteByTypeAndDateBefore(NotificationType.LOUNGE_REPLY, before);
        log.info("[DataCleanupService] 1년 지난 라운지 기록 정리. 글: {}, 답글: {}, 신고: {}, 투표: {}, 답글 알림: {}",
                posts, replies, reports, votes, notifications);
    }

    @Transactional
    @Scheduled(cron = "0 20 4 * * *", zone = "Asia/Seoul")
    public void deleteExpiredDevices() {
        LocalDateTime before = LocalDateTime.now().minusYears(DEVICE_RETENTION_YEARS);
        // 문의는 기기를 지워도 내용이 남고, 닉네임 신고에는 신고한 기기가 남으므로 따로 지운다.
        int suggestions = suggestionRepository.deleteByCreatedAtBefore(before);
        int dataReports = dataReportRepository.deleteByCreatedAtBefore(before);
        int nicknameReports = nicknameReportRepository.deleteByCreatedAtBefore(before);
        int devices = deviceRepository.deleteByLastVisitedAtBefore(before);
        log.info("[DataCleanupService] 3년 지난 기록 정리. 기기: {}, 문의: {}, 정보 수정 요청: {}, 닉네임 신고: {}",
                devices, suggestions, dataReports, nicknameReports);
    }
}
