package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import org.springframework.ai.chat.model.ToolContext;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 질문 하나를 처리하는 동안 도구가 쓰는 정보. AI에는 전달되지 않는다.
 *
 * @param onStatus 진행 상태 문구를 앱에 알린다
 * @param onSource 조회한 화면을 출처로 남긴다
 */
record ChatToolSession(Campus campus, Consumer<String> onStatus, Consumer<ChatSource> onSource) {

    private static final String KEY = "chatToolSession";

    Map<String, Object> toContext() {
        return Map.of(KEY, this);
    }

    static ChatToolSession from(ToolContext context) {
        return (ChatToolSession) context.getContext().get(KEY);
    }
}
