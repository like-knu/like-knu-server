package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.controller.dto.chat.ChatConversationResponse;
import com.woopaca.likeknu.controller.dto.chat.ChatStatusResponse;
import com.woopaca.likeknu.exception.BusinessException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;

/**
 * 답변을 만들어 앱에 스트리밍한다. AI는 앱의 연결과 따로 구독하므로 연결이 끊겨도 끝까지 만들어 저장하고,
 * 중지 요청, 시간 초과, 서버 종료 때만 멈춘다. 중지는 답변을 만드는 서버가 받아야 하므로 서버가 한 대일 때만 동작한다.
 */
@Slf4j
@Service
public class ChatService {

    private static final String UNAVAILABLE_MESSAGE = "지금은 챗봇을 사용할 수 없어요.";
    private static final String FAILURE_MESSAGE = "답변을 만들지 못했어요. 잠시 후 다시 질문해 주세요.";
    private static final String TIMEOUT_MESSAGE = "답변이 너무 오래 걸려 멈췄어요. 다시 질문해 주세요.";
    private static final String REFUSAL_MESSAGE = "이 질문에는 답변할 수 없어요. 다른 내용을 질문해 주세요.";

    private final ChatConversationService conversationService;
    private final ChatAssistant assistant;
    private final Duration answerTimeout;
    private final Map<Long, ChatAnswer> answers = new ConcurrentHashMap<>();

    public ChatService(ChatConversationService conversationService, ObjectProvider<ChatAssistant> assistant,
                       @Value("${chat.answer-timeout:60s}") Duration answerTimeout) {
        this.conversationService = conversationService;
        this.assistant = assistant.getIfAvailable();
        this.answerTimeout = answerTimeout;
    }

    public Flux<ChatEvent> ask(String deviceId, String conversationId, String content) {
        if (assistant == null) {
            throw new BusinessException(UNAVAILABLE_MESSAGE);
        }
        ChatTurn turn = conversationService.begin(deviceId, conversationId, content);
        ChatAnswer answer = new ChatAnswer(turn);
        answers.put(turn.messageId(), answer);

        ChatToolSession session = new ChatToolSession(turn.campus(), answer::showStatus, answer::addSource);
        Disposable subscription = Flux.defer(() -> assistant.answer(turn, session))
                .takeUntilOther(Mono.delay(answerTimeout).then(Mono.error(new TimeoutException())))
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

    public ChatStatusResponse getStatus(String deviceId) {
        ChatStatusResponse.InProgress inProgress = StringUtils.hasText(deviceId)
                ? conversationService.getInProgress(deviceId).orElse(null) : null;
        return new ChatStatusResponse(assistant != null, inProgress);
    }

    public ChatConversationResponse getConversation(String deviceId, String conversationId) {
        return conversationService.getConversation(deviceId, conversationId);
    }

    public void deleteConversation(String deviceId, String conversationId) {
        conversationService.deleteConversation(deviceId, conversationId)
                .forEach(messageId -> cancel(messageId, ChatMessageStatus.STOPPED));
    }

    @PreDestroy
    void stopAll() {
        answers.keySet().forEach(messageId -> cancel(messageId, ChatMessageStatus.FAILED));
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
        answer.complete(saved, saved.isRefused() ? REFUSAL_MESSAGE : failureMessage);
    }

    private boolean save(Long messageId, ChatAnswer.Result result) {
        try {
            conversationService.finish(messageId, result.status(), result.content(), result.sources());
            return true;
        } catch (RuntimeException exception) {
            log.error("[ChatService] 답변 저장 실패. messageId: {}", messageId, exception);
            return false;
        }
    }
}
