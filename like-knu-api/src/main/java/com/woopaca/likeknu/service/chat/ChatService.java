package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.controller.dto.chat.ChatConversationResponse;
import com.woopaca.likeknu.controller.dto.chat.ChatStatusResponse;
import com.woopaca.likeknu.exception.BusinessException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeoutException;

/**
 * 답변을 만들어 앱에 스트리밍한다. AI는 앱의 연결과 따로 구독하므로 연결이 끊겨도 끝까지 만들어 저장하고,
 * 중지 요청과 시간 초과, 서버가 꺼질 때까지 끝나지 않은 경우에만 멈춘다. 중지는 답변을 만드는 서버가 받아야 하므로 서버가 한 대일 때만 동작한다.
 */
@Slf4j
@Service
public class ChatService {

    private static final String UNAVAILABLE_MESSAGE = "지금은 챗봇을 사용할 수 없어요.";
    private static final String BUSY_MESSAGE = "지금 질문이 몰리고 있어요. 잠시 후 다시 질문해 주세요.";
    private static final String FAILURE_MESSAGE = "답변을 만들지 못했어요. 잠시 후 다시 질문해 주세요.";
    private static final String TIMEOUT_MESSAGE = "답변이 너무 오래 걸려 멈췄어요. 다시 질문해 주세요.";
    private static final String REFUSAL_MESSAGE = "이 질문에는 답변할 수 없어요. 다른 내용을 질문해 주세요.";

    private final ChatConversationService conversationService;
    private final ChatAssistant assistant;
    private final ChatBudget budget;
    private final ChatRollout rollout;
    private final ChatIpLimiter ipLimiter;
    private final ChatPrice price;
    private final ChatProperties properties;
    /** 동시에 만들 수 있는 답변의 남은 자리 */
    private final Semaphore slots;
    private final Map<Long, ChatAnswer> answers = new ConcurrentHashMap<>();

    public ChatService(ChatConversationService conversationService, ObjectProvider<ChatAssistant> assistant,
                       ChatBudget budget, ChatRollout rollout, ChatIpLimiter ipLimiter, ChatPrice price,
                       ChatProperties properties) {
        this.conversationService = conversationService;
        this.assistant = assistant.getIfAvailable();
        this.budget = budget;
        this.rollout = rollout;
        this.ipLimiter = ipLimiter;
        this.price = price;
        this.properties = properties;
        this.slots = new Semaphore(properties.maxConcurrent());
    }

    public Flux<ChatEvent> ask(String deviceId, String ip, String conversationId, String content,
                               String announcementId) {
        if (!isAvailable(deviceId)) {
            throw new BusinessException(UNAVAILABLE_MESSAGE);
        }
        if (ipLimiter.isExceeded(ip) || !slots.tryAcquire()) {
            throw new BusinessException(BUSY_MESSAGE);
        }
        ChatTurn turn = begin(deviceId, conversationId, content, announcementId);
        ipLimiter.record(ip);
        ChatUsageMeter meter = new ChatUsageMeter(price);
        ChatAnswer answer = new ChatAnswer(turn, meter);
        answers.put(turn.messageId(), answer);

        ChatToolSession session = new ChatToolSession(turn.campus(), turn.departmentId(), turn.question(), answer);
        if (turn.announcement() != null) {
            session.askAbout(turn.announcement().id());
        }
        Disposable subscription = Flux.defer(() -> assistant.answer(turn, session, meter))
                .takeUntilOther(Mono.delay(properties.answerTimeout()).then(Mono.error(new TimeoutException())))
                .subscribeOn(Schedulers.boundedElastic())
                .publishOn(Schedulers.boundedElastic())
                .subscribe(answer::append,
                        error -> fail(turn.messageId(), answer, error),
                        () -> finish(turn.messageId(), answer, ChatMessageStatus.COMPLETED, FAILURE_MESSAGE));
        answer.follow(subscription);
        return answer.events();
    }

    /** 이미 끝난 답변이면 아무것도 하지 않는다. 서버가 꺼져 진행 중으로만 남은 답변은 DB에서 중지로 바꾼다. */
    public void stop(String deviceId, Long messageId) {
        conversationService.validateOwner(deviceId, messageId);
        if (answers.containsKey(messageId)) {
            cancel(messageId, ChatMessageStatus.STOPPED);
            return;
        }
        conversationService.stopInterrupted(messageId);
    }

    /** 공개 비율과 관계없이 지금 답변을 만들 수 있는지 여부 */
    public boolean isRunning() {
        return assistant != null && budget.isAvailable();
    }

    public ChatStatusResponse getStatus(String deviceId) {
        if (!StringUtils.hasText(deviceId)) {
            return new ChatStatusResponse(isAvailable(deviceId), properties.dailyQuestions(), null, null, null);
        }
        return new ChatStatusResponse(isAvailable(deviceId), properties.dailyQuestions(),
                conversationService.getRemainingQuestions(deviceId),
                conversationService.getInProgress(deviceId).orElse(null),
                conversationService.getLatestAnswer(deviceId).orElse(null));
    }

    public void evaluate(String deviceId, Long messageId, ChatFeedback feedback) {
        conversationService.evaluate(deviceId, messageId, feedback);
    }

    public ChatConversationResponse getConversation(String deviceId, String conversationId) {
        return conversationService.getConversation(deviceId, conversationId);
    }

    public void deleteConversation(String deviceId, String conversationId) {
        conversationService.deleteConversation(deviceId, conversationId)
                .forEach(messageId -> cancel(messageId, ChatMessageStatus.STOPPED));
    }

    /** 저장까지 끝나지 않은 답변의 수 */
    int countAnswering() {
        return answers.size();
    }

    /** {@link ChatShutdown}이 기다려도 끝나지 않은 답변을 멈춘다. */
    @PreDestroy
    void stopAll() {
        answers.keySet().forEach(messageId -> cancel(messageId, ChatMessageStatus.FAILED));
    }

    private boolean isAvailable(String deviceId) {
        return isRunning() && rollout.isOpenTo(deviceId);
    }

    private ChatTurn begin(String deviceId, String conversationId, String content, String announcementId) {
        try {
            return conversationService.begin(deviceId, conversationId, content, announcementId);
        } catch (RuntimeException exception) {
            slots.release();
            throw exception;
        }
    }

    private void cancel(Long messageId, ChatMessageStatus status) {
        ChatAnswer answer = answers.get(messageId);
        if (answer == null) {
            return;
        }
        answer.cancelAi();
        finish(messageId, answer, status, FAILURE_MESSAGE);
    }

    private void fail(Long messageId, ChatAnswer answer, Throwable error) {
        if (error instanceof TimeoutException) {
            log.warn("[ChatService] 답변 시간 초과. messageId: {}", messageId);
            finish(messageId, answer, ChatMessageStatus.FAILED, TIMEOUT_MESSAGE);
            return;
        }
        if (budget.suspendIfAccountError(error)) {
            log.warn("[ChatService] AI 계정을 쓸 수 없어 챗봇을 잠시 닫음. messageId: {}", messageId);
            finish(messageId, answer, ChatMessageStatus.FAILED, UNAVAILABLE_MESSAGE);
            return;
        }
        log.error("[ChatService] 답변 실패. messageId: {}", messageId, error);
        finish(messageId, answer, ChatMessageStatus.FAILED, FAILURE_MESSAGE);
    }

    private void finish(Long messageId, ChatAnswer answer, ChatMessageStatus status, String failureMessage) {
        ChatAnswer.Result result = answer.close(status);
        if (result == null) {
            return;
        }
        ChatAnswer.Result saved = save(messageId, result) || save(messageId, result) ? result : result.toFailed();
        answers.remove(messageId);
        slots.release();
        answer.complete(saved, saved.isRefused() ? REFUSAL_MESSAGE : failureMessage);
        updateBudget(saved);
    }

    private void updateBudget(ChatAnswer.Result result) {
        try {
            if (result.status() == ChatMessageStatus.COMPLETED) {
                budget.resume();
            }
            budget.alertIfNeeded();
        } catch (RuntimeException exception) {
            log.error("[ChatService] 예산 확인 실패.", exception);
        }
    }

    private boolean save(Long messageId, ChatAnswer.Result result) {
        try {
            conversationService.finish(messageId, result.status(), result.content(), result.sources(),
                    result.usage());
            return true;
        } catch (RuntimeException exception) {
            log.error("[ChatService] 답변 저장 실패. messageId: {}", messageId, exception);
            return false;
        }
    }
}
