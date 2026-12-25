package com.woopaca.likeknu.controller.dto.chat;

/**
 * @param available 챗봇을 쓸 수 있는지 여부. false면 앱에서 입구를 숨긴다.
 * @param inProgress 만들고 있는 답변. 없으면 null
 */
public record ChatStatusResponse(boolean available, InProgress inProgress) {

    public record InProgress(String conversationId, Long messageId) {
    }
}
