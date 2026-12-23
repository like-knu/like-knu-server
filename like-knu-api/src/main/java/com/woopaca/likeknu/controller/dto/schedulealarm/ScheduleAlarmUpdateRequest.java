package com.woopaca.likeknu.controller.dto.schedulealarm;

import com.woopaca.likeknu.ScheduleAlarmTiming;

import java.util.Set;

public record ScheduleAlarmUpdateRequest(String deviceId, Set<ScheduleAlarmTiming> timings) {
}
