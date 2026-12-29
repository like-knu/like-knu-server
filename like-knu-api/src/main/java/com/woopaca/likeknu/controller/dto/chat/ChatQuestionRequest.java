package com.woopaca.likeknu.controller.dto.chat;

/**
 * @param conversationId 이어서 질문할 대화. 새 대화면 null
 * @param announcementId 학생이 보면서 묻는 공지. 없으면 null
 */
public record ChatQuestionRequest(String conversationId, String content, String announcementId) {
}
