package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.Campus;

public record CreateLoungeReplyRequest(
        String deviceId,
        Campus campus,
        String content
) {
}
