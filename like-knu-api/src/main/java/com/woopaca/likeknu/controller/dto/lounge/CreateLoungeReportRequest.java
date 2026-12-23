package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.LoungeReportTargetType;

public record CreateLoungeReportRequest(
        String deviceId,
        LoungeReportTargetType targetType,
        Long targetId,
        String reason
) {
}
