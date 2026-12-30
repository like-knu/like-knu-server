package com.woopaca.likeknu.controller.dto.chat;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.service.chat.ChatSource;

import java.time.LocalDateTime;
import java.util.List;

/** 메시지의 sources는 답변에 사용한 앱 화면이고, 질문이면 학생이 질문할 때 보고 있던 공지다. */
public record ChatConversationResponse(String conversationId, List<Message> messages) {

    public record Message(Long messageId, ChatRole role, ChatMessageStatus status, String content,
                          List<ChatSource> sources, ChatFeedback feedback, LocalDateTime createdAt) {
    }
}
