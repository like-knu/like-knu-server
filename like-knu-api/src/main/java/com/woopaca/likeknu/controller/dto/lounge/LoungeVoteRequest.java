package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeVoteChoice;

public record LoungeVoteRequest(
        String deviceId,
        Campus campus,
        LoungeVoteChoice choice
) {
}
