package com.woopaca.likeknu.controller.dto.chat;

/**
 * @param available 챗봇을 쓸 수 있는지 여부. false면 앱에서 입구를 숨긴다.
 * @param dailyQuestions 하루에 질문할 수 있는 횟수
 * @param remainingQuestions 오늘 남은 횟수. 기기를 모르면 null
 * @param inProgress 만들고 있는 답변. 없으면 null
 * @param latestAnswer 가장 최근 답변. 앱이 응답을 받기 전에 끊겼을 때 질문이 저장됐는지 확인한다. 없으면 null
 */
public record ChatStatusResponse(boolean available, int dailyQuestions, Integer remainingQuestions,
                                 InProgress inProgress, LatestAnswer latestAnswer) {

    public record InProgress(String conversationId, Long messageId) {
    }

    public record LatestAnswer(String conversationId, Long messageId) {
    }
}
