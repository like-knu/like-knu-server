package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.Campus;

public record CreateLoungePostRequest(
        String deviceId,
        Campus campus,
        Long questionId,
        String content
) {
}
