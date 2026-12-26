package com.woopaca.likeknu.controller.dto.chat;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.service.chat.ChatSource;

import java.time.LocalDateTime;
import java.util.List;

public record ChatConversationResponse(String conversationId, List<Message> messages) {

    public record Message(Long messageId, ChatRole role, ChatMessageStatus status, String content,
                          List<ChatSource> sources, ChatFeedback feedback, LocalDateTime createdAt) {
    }
}
