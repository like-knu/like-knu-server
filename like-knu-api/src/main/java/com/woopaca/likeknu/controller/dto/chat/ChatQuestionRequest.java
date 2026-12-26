package com.woopaca.likeknu.controller.dto.chat;

/**
 * @param conversationId 이어서 질문할 대화. 새 대화면 null
 */
public record ChatQuestionRequest(String conversationId, String content) {
}
