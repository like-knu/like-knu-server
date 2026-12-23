package com.woopaca.likeknu.controller.dto.schedulealarm;

import com.woopaca.likeknu.ScheduleAlarmTiming;

import java.util.Collection;
import java.util.List;

/**
 * 알림을 받지 않으면 timings는 빈 목록이다.
 */
public record ScheduleAlarmResponse(List<ScheduleAlarmTiming> timings) {

    public static ScheduleAlarmResponse from(Collection<ScheduleAlarmTiming> timings) {
        return new ScheduleAlarmResponse(timings.stream()
                .sorted()
                .toList());
    }
}
