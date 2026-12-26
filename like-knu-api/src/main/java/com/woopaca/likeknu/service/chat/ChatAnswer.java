package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.util.StringUtils;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 만들고 있는 답변 하나. AI, 도구, 중지 요청이 서로 다른 스레드에서 부르므로 모든 상태를 잠그고 바꾼다.
 * 앱의 연결이 끊겨도 이벤트만 버려지고 내용은 계속 쌓인다.
 */
class ChatAnswer {

    private static final int MAX_SUGGESTED_SOURCES = 5;
    private static final String TRUNCATED_NOTICE = "\n\n(답변이 길어 여기까지만 보여드려요.)";

    private final Sinks.Many<ChatEvent> events = Sinks.many().unicast().onBackpressureBuffer();
    private final Disposable.Swap aiSubscription = Disposables.swap();
    private final ChatUsageMeter meter;
    private final StringBuilder content = new StringBuilder();
    private final Set<ChatSource> sources = new LinkedHashSet<>();
    private List<ChatSource> suggestedSources = List.of();
    private final Set<String> deletedAnnouncementIds = new HashSet<>();
    private boolean onlyMentioned;
    private FinishReasonCategory finishReason = FinishReasonCategory.UNSPECIFIED;
    private boolean closed;

    ChatAnswer(ChatTurn turn, ChatUsageMeter meter) {
        this.meter = meter;
        emit(new ChatEvent.Created(turn.conversationId(), turn.messageId()));
    }

    Flux<ChatEvent> events() {
        return events.asFlux();
    }

    void follow(Disposable subscription) {
        aiSubscription.update(subscription);
    }

    void cancelAi() {
        aiSubscription.dispose();
    }

    synchronized void append(ChatResponse response) {
        if (closed || response.getResult() == null) {
            return;
        }
        FinishReasonCategory reason = response.getResult().getMetadata().getFinishReasonCategory();
        if (reason != FinishReasonCategory.UNSPECIFIED) {
            finishReason = reason;
        }
        appendText(response.getResult().getOutput().getText());
    }

    synchronized void showStatus(String message) {
        if (closed) {
            return;
        }
        // 도구를 부르기 전에 한 말과 조회한 뒤의 답변이 붙지 않게 한다.
        if (!content.isEmpty() && content.charAt(content.length() - 1) != '\n') {
            appendText("\n\n");
        }
        emit(new ChatEvent.Status(message));
    }

    synchronized void addSource(ChatSource source) {
        sources.add(source);
    }

    synchronized void suggestSources(List<ChatSource> suggested, boolean onlyMentioned) {
        suggestedSources = List.copyOf(suggested);
        this.onlyMentioned = onlyMentioned;
    }

    synchronized void excludeDeleted(String announcementId) {
        deletedAnnouncementIds.add(announcementId);
    }

    /**
     * 더는 내용이 바뀌지 않게 닫는다. AI의 완료와 중지 요청이 겹치면 먼저 부른 쪽만 결과를 받는다.
     *
     * @return 저장할 결과. 이미 닫혔으면 null
     */
    synchronized Result close(ChatMessageStatus requested) {
        if (closed) {
            return null;
        }
        boolean isUnusable = finishReason == FinishReasonCategory.FILTERED || !StringUtils.hasText(content);
        ChatMessageStatus status = requested == ChatMessageStatus.COMPLETED && isUnusable
                ? ChatMessageStatus.FAILED : requested;
        if (status == ChatMessageStatus.COMPLETED && finishReason == FinishReasonCategory.TRUNCATED) {
            appendText(TRUNCATED_NOTICE);
        }
        closed = true;
        return new Result(status, content.toString().strip(),
                status == ChatMessageStatus.FAILED ? List.of() : usedSources(),
                finishReason == FinishReasonCategory.FILTERED, meter.total());
    }

    /** 결과를 저장한 뒤에 부른다. 앱이 마지막 이벤트를 받고 바로 다시 불러와도 끝난 답변이 보인다. */
    synchronized void complete(Result result, String failureMessage) {
        if (result.status() == ChatMessageStatus.FAILED) {
            emit(new ChatEvent.Failed(failureMessage));
        } else {
            if (!result.sources().isEmpty()) {
                emit(new ChatEvent.Sources(result.sources()));
            }
            emit(new ChatEvent.Done(result.status()));
        }
        events.tryEmitComplete();
    }

    private List<ChatSource> usedSources() {
        List<ChatSource> used = new ArrayList<>(sources);
        if (used.stream().noneMatch(source -> source.type() == ChatSource.Type.ANNOUNCEMENT)) {
            used.addAll(pickSuggested());
        }
        return List.copyOf(used);
    }

    /** 답변에서 말한 공지를 고른다. 하나도 없으면 가장 잘 맞는 공지로 대신한다. */
    private List<ChatSource> pickSuggested() {
        String answer = toComparable(content.toString());
        List<ChatSource> existing = suggestedSources.stream()
                .filter(source -> !deletedAnnouncementIds.contains(source.id()))
                .toList();
        List<ChatSource> mentioned = existing.stream()
                .filter(source -> answer.contains(toComparable(source.title())))
                .limit(MAX_SUGGESTED_SOURCES)
                .toList();
        return mentioned.isEmpty() && !onlyMentioned
                ? existing.stream().limit(MAX_SUGGESTED_SOURCES).toList() : mentioned;
    }

    /** AI가 말머리를 빼거나 기호와 띄어쓰기를 바꿔 적어도 같은 제목으로 본다. */
    private static String toComparable(String text) {
        return text.replaceAll("\\[[^\\]]*]", "").replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private void appendText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        content.append(text);
        emit(new ChatEvent.Delta(text));
    }

    /** 앱이 떠났으면 전달에 실패하지만 답변은 계속 만들어야 하므로 결과를 확인하지 않는다. */
    private void emit(ChatEvent event) {
        events.tryEmitNext(event);
    }

    record Result(ChatMessageStatus status, String content, List<ChatSource> sources, boolean isRefused,
                  ChatUsageMeter.Total usage) {

        Result toFailed() {
            return new Result(ChatMessageStatus.FAILED, content, List.of(), false, usage);
        }
    }
}
