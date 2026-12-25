package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.ChatMessageStatus;

import java.util.List;

/**
 * 앱에 순서대로 보내는 답변 이벤트
 */
public sealed interface ChatEvent {

    /** SSE의 event 이름 */
    String name();

    /** 항상 첫 이벤트. 앱은 이 값으로 답변을 중지하고, 연결이 끊기면 다시 불러온다. */
    record Created(String conversationId, Long messageId) implements ChatEvent {

        @Override
        public String name() {
            return "created";
        }
    }

    record Status(String message) implements ChatEvent {

        @Override
        public String name() {
            return "status";
        }
    }

    record Delta(String text) implements ChatEvent {

        @Override
        public String name() {
            return "delta";
        }
    }

    record Sources(List<ChatSource> sources) implements ChatEvent {

        @Override
        public String name() {
            return "sources";
        }
    }

    /** 마지막 이벤트. status는 COMPLETED 또는 STOPPED */
    record Done(ChatMessageStatus status) implements ChatEvent {

        @Override
        public String name() {
            return "done";
        }
    }

    /** 답변에 실패했을 때의 마지막 이벤트 */
    record Failed(String message) implements ChatEvent {

        @Override
        public String name() {
            return "error";
        }
    }
}
