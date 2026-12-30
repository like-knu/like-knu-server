package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.service.chat.NamedSourceFinder.NamedSource;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.util.StringUtils;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 만들고 있는 답변 하나. AI, 도구, 중지 요청이 서로 다른 스레드에서 부르므로 모든 상태를 잠그고 바꾼다.
 * 앱의 연결이 끊겨도 이벤트만 버려지고 내용은 계속 쌓인다.
 */
class ChatAnswer {

    private static final int MAX_SUGGESTED_SOURCES = 5;
    private static final String TRUNCATED_NOTICE = "\n\n(답변이 길어 여기까지만 보여드려요.)";

    /** 농담마다 'ㅋㅋ'로 시작하는데, 지시문으로 막으면 농담이 딱딱해져서 보내기 전에 지운다. */
    private static final Pattern LEADING_LAUGH = Pattern.compile("^[ㅋㅎ~!,.\\s]+");

    private final Sinks.Many<ChatEvent> events = Sinks.many().unicast().onBackpressureBuffer();
    private final Disposable.Swap aiSubscription = Disposables.swap();
    private final ChatUsageMeter meter;
    private final StringBuilder content = new StringBuilder();
    private final StringBuilder droppedLaugh = new StringBuilder();
    private final Set<ChatSource> sources = new LinkedHashSet<>();
    /** 셔틀 운행 종료 공지처럼 다른 조회에 딸려 온 공지 */
    private final Set<ChatSource> noticeSources = new LinkedHashSet<>();
    private final Set<ChatSource> suggestedSources = new LinkedHashSet<>();
    private final Set<NamedSource> namedSources = new LinkedHashSet<>();
    /** 마지막 조회에서 하나만 찾은 장소나 동아리. 여럿이거나 없으면 null이다. */
    private ChatSource lastOnlySource;
    private final Set<String> deletedAnnouncementIds = new HashSet<>();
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

    ChatUsageMeter meter() {
        return meter;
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

    synchronized void addNoticeSource(ChatSource source) {
        noticeSources.add(source);
    }

    synchronized void suggestSources(List<ChatSource> suggested) {
        suggestedSources.addAll(suggested);
    }

    synchronized void suggestNamedSources(List<NamedSource> suggested) {
        namedSources.addAll(suggested);
        lastOnlySource = suggested.size() == 1 ? suggested.get(0).source() : null;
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
        if (content.isEmpty() && StringUtils.hasText(droppedLaugh)) {
            write(droppedLaugh.toString());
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
                finishReason == FinishReasonCategory.FILTERED, meter.close());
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
        Set<ChatSource> used = new LinkedHashSet<>(sources);
        if (used.stream().noneMatch(source -> source.type() == ChatSource.Type.ANNOUNCEMENT)) {
            used.addAll(pickSuggested());
        }
        used.addAll(pickNamed());
        used.addAll(noticeSources);
        return List.copyOf(used);
    }

    /** 검색한 공지 중 답변에서 말한 것만 고른다. 없다고 답했을 때 관련 없는 공지를 보여 주지 않게 한다. */
    private List<ChatSource> pickSuggested() {
        List<ChatSource> existing = suggestedSources.stream()
                .filter(source -> !deletedAnnouncementIds.contains(source.id()))
                .toList();
        return new MentionedSourceFinder(existing).find(content.toString())
                .stream()
                .limit(MAX_SUGGESTED_SOURCES)
                .toList();
    }

    /** 답변에서 이름을 말한 것만 고른다. 말한 이름이 없으면 이름을 줄여 말했을 수 있어 마지막에 찾은 하나를 고른다. */
    private List<ChatSource> pickNamed() {
        List<ChatSource> named = new NamedSourceFinder(namedSources).find(content.toString());
        if (named.isEmpty() && lastOnlySource != null) {
            return List.of(lastOnlySource);
        }
        return named.stream().limit(MAX_SUGGESTED_SOURCES).toList();
    }

    private void appendText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        // 웃음소리가 여러 조각으로 나뉘어 와도 다른 말이 나올 때까지 지운다.
        Matcher laugh = LEADING_LAUGH.matcher(text);
        if (content.isEmpty() && laugh.find()) {
            droppedLaugh.append(laugh.group());
            text = text.substring(laugh.end());
        }
        write(text);
    }

    private void write(String text) {
        if (text.isEmpty()) {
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
