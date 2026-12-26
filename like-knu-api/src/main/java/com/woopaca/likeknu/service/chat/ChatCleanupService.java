package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.repository.ChatConversationRepository;
import com.woopaca.likeknu.repository.ChatMessageRepository;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 30일이 지난 질문과 답변을 지운다. 비용 기록은 어느 기기의 것인지 알 수 없게 하고 남긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatCleanupService {

    private static final int RETENTION_DAYS = 30;

    private final ChatMessageRepository messageRepository;
    private final ChatConversationRepository conversationRepository;
    private final ChatUsageRepository usageRepository;

    @Transactional
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void deleteExpired() {
        LocalDateTime before = LocalDateTime.now().minusDays(RETENTION_DAYS);
        // 계속 이어 온 대화도 오래된 메시지는 지운다.
        int messages = messageRepository.deleteByCreatedAtBefore(before);
        int conversations = conversationRepository.deleteByLastUsedAtBefore(before);
        int usages = usageRepository.clearDeviceIds(before);
        log.info("[ChatCleanupService] 30일 지난 기록 정리. 메시지: {}, 대화: {}, 사용량의 기기: {}",
                messages, conversations, usages);
    }
}
