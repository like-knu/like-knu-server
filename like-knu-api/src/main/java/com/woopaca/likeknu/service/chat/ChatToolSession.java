package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.service.chat.NamedSourceFinder.NamedSource;
import org.springframework.ai.chat.model.ToolContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 질문 하나를 처리하는 동안 도구가 쓰는 정보. AI에는 전달되지 않는다.
 */
class ChatToolSession {

    private static final String KEY = "chatToolSession";

    private final Campus campus;
    private final Long departmentId;
    private final String question;
    private final ChatAnswer answer;
    private final List<String> announcementIds = new ArrayList<>();

    /**
     * @param departmentId 학생이 고른 학과. 고르지 않았으면 null
     */
    ChatToolSession(Campus campus, Long departmentId, String question, ChatAnswer answer) {
        this.campus = campus;
        this.departmentId = departmentId;
        this.question = question;
        this.answer = answer;
    }

    Map<String, Object> toContext() {
        return Map.of(KEY, this);
    }

    static ChatToolSession from(ToolContext context) {
        return (ChatToolSession) context.getContext().get(KEY);
    }

    Campus campus() {
        return campus;
    }

    Long departmentId() {
        return departmentId;
    }

    String question() {
        return question;
    }

    /** 진행 상태 문구를 앱에 알린다. */
    void showStatus(String message) {
        answer.showStatus(message);
    }

    /** 조회한 화면을 출처로 남긴다. */
    void addSource(ChatSource source) {
        answer.addSource(source);
    }

    /** 다른 조회에 딸려 온 공지를 출처로 남긴다. 검색에서 찾은 공지를 밀어내지 않는다. */
    void addNoticeSource(ChatSource source) {
        answer.addNoticeSource(source);
    }

    /**
     * 검색에서 찾은 공지를 출처 후보로 남긴다. 답변에서 말한 것만 쓰고, 본문을 읽은 공지가 있으면 쓰지 않는다.
     */
    void suggestSources(List<ChatSource> sources) {
        answer.suggestSources(sources);
    }

    /** 찾은 장소, 학교 사이트, 동아리를 출처 후보로 남긴다. 답변에서 이름을 말한 것만 쓴다. 찾지 못했으면 빈 목록을 남긴다. */
    void suggestNamedSources(List<NamedSource> sources) {
        answer.suggestNamedSources(sources);
    }

    /** 학교가 지운 공지는 출처로 쓰지 않는다. */
    void excludeDeleted(String announcementId) {
        answer.excludeDeleted(announcementId);
    }

    /**
     * AI에 긴 공지 ID 대신 알려 줄 번호를 정한다. AI가 ID를 잘못 옮겨 적거나 검색하지 않은 공지를 여는 일을 막는다.
     */
    synchronized int numberOf(String announcementId) {
        if (!announcementIds.contains(announcementId)) {
            announcementIds.add(announcementId);
        }
        return announcementIds.indexOf(announcementId) + 1;
    }

    synchronized Optional<String> findAnnouncementId(int number) {
        return number < 1 || number > announcementIds.size()
                ? Optional.empty() : Optional.of(announcementIds.get(number - 1));
    }
}
