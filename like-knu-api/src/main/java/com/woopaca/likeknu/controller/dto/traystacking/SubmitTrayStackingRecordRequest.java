package com.woopaca.likeknu.controller.dto.traystacking;

import com.woopaca.likeknu.Campus;

public record SubmitTrayStackingRecordRequest(
        String deviceId,
        String roundId,
        Campus campus,
        int floors,
        int perfects
) {
}
