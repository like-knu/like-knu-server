package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;

import java.util.List;

/**
 * 질문 하나를 처리하는 데 필요한 정보
 *
 * @param messageId 답변 메시지 ID
 * @param departmentId 학생이 고른 학과. 고르지 않았으면 null
 * @param history 이전 질문과 답변. 오래된 순
 */
public record ChatTurn(String conversationId, Long messageId, Campus campus, Long departmentId,
                       String question, List<Exchange> history) {

    public record Exchange(String question, String answer) {
    }
}
