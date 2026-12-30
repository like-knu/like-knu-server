package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.entity.ChatUsage;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ChatUsageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 기기의 하루 질문 횟수를 센다. 완료한 답변과 학생이 중지한 답변만 세고, 답변에 실패하면 돌려준다.
 * 설정에 등록한 운영자 기기는 횟수를 제한하지 않는다. 사용량은 똑같이 남겨 예산에 넣는다.
 */
@Component
@RequiredArgsConstructor
class ChatUsageLimiter {

    /** 답변 하나에 드는 비용을 넉넉하게 잡은 값. 동시에 만드는 답변도 예산에 넣는다. */
    private static final BigDecimal RESERVED_COST = new BigDecimal("0.01");
    /** 실패한 질문에도 비용이 들므로, 실패를 포함한 횟수는 하루 횟수의 이만큼까지만 받는다. */
    private static final int MAX_ATTEMPTS_MULTIPLIER = 3;

    private final ChatUsageRepository usageRepository;
    private final ChatProperties properties;
    private final ChatPrice price;

    /** 기기 행을 잠근 트랜잭션 안에서 불러야 겹친 질문이 횟수를 넘지 못한다. */
    void validateRemaining(String deviceId) {
        if (getRemaining(deviceId) > 0) {
            return;
        }
        throw new BusinessException("오늘 질문 횟수를 모두 썼어요. 내일 다시 질문해 주세요.");
    }

    void reserve(String deviceId, Long messageId, LocalDateTime now) {
        usageRepository.save(new ChatUsage(messageId, deviceId, price.model(), RESERVED_COST, now));
    }

    void finish(Long messageId, ChatMessageStatus status, ChatUsageMeter.Total total) {
        usageRepository.findByMessageId(messageId)
                .ifPresent(usage -> usage.finish(status, total.inputTokens(), total.outputTokens(),
                        total.cacheReadTokens(), total.cacheWriteTokens(), total.cost()));
    }

    void interrupt(Long messageId) {
        usageRepository.findByMessageId(messageId)
                .ifPresent(ChatUsage::interrupt);
    }

    /** 제한하지 않는 기기는 앱에서 질문이 막히지 않게 늘 하루 횟수가 그대로 남은 것으로 알려 준다. */
    int getRemaining(String deviceId) {
        if (properties.openDevices().contains(deviceId)) {
            return properties.dailyQuestions();
        }
        List<ChatUsage> today = usageRepository.findByDeviceIdAndCreatedAtGreaterThanEqual(
                deviceId, LocalDate.now().atStartOfDay());
        LocalDateTime expiry = LocalDateTime.now().minus(ChatConversationService.ANSWER_EXPIRY);
        int counted = (int) today.stream()
                .filter(usage -> isCounted(usage, expiry))
                .count();
        int attemptsLeft = properties.dailyQuestions() * MAX_ATTEMPTS_MULTIPLIER - today.size();
        return Math.max(0, Math.min(properties.dailyQuestions() - counted, attemptsLeft));
    }

    private static boolean isCounted(ChatUsage usage, LocalDateTime expiry) {
        return switch (usage.getStatus()) {
            case COMPLETED, STOPPED -> true;
            case IN_PROGRESS -> usage.getCreatedAt().isAfter(expiry);
            case FAILED -> false;
        };
    }
}
