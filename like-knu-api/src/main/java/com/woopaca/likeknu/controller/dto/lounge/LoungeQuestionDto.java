package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.entity.LoungeQuestion;

/**
 * @param vote 둘 중 하나를 고르는 질문이 아니면 null
 */
public record LoungeQuestionDto(
        Long questionId,
        String question,
        LoungeVoteDto vote
) {

    public static LoungeQuestionDto of(LoungeQuestion question, LoungeVoteDto vote) {
        return new LoungeQuestionDto(question.getId(), question.getQuestion(), vote);
    }
}
