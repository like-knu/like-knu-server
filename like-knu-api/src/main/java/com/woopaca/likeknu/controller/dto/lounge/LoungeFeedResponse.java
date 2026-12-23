package com.woopaca.likeknu.controller.dto.lounge;

import java.util.List;

public record LoungeFeedResponse(
        LoungeQuestionDto todayQuestion,
        LoungePostDto hotPost,
        List<LoungePostDto> posts
) {
}
