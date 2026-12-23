package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.LoungeReactionType;

public record ToggleLoungeReactionRequest(
        String deviceId,
        LoungeReactionType reactionType
) {
}
