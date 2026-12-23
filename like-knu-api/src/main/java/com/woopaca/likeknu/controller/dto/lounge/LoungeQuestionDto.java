package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.entity.LoungeQuestion;

public record LoungeQuestionDto(
        Long questionId,
        String question
) {

    public static LoungeQuestionDto of(LoungeQuestion question) {
        return new LoungeQuestionDto(question.getId(), question.getQuestion());
    }
}
