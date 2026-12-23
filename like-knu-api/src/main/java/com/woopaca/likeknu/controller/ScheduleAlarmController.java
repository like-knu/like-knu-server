package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedulealarm.ScheduleAlarmResponse;
import com.woopaca.likeknu.controller.dto.schedulealarm.ScheduleAlarmUpdateRequest;
import com.woopaca.likeknu.service.schedulealarm.ScheduleAlarmService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/schedule-alarms")
@RequiredArgsConstructor
public class ScheduleAlarmController {

    private final ScheduleAlarmService scheduleAlarmService;

    @GetMapping
    public ResponseDto<ScheduleAlarmResponse> getScheduleAlarm(@RequestParam("deviceId") String deviceId) {
        return ResponseDto.of(scheduleAlarmService.getScheduleAlarm(deviceId));
    }

    @GetMapping("/upcoming")
    public ResponseDto<List<ScheduleDto>> getUpcomingSchedules() {
        return ResponseDto.of(scheduleAlarmService.getUpcomingSchedules());
    }

    @PutMapping
    public ResponseDto<ScheduleAlarmResponse> updateScheduleAlarm(@RequestBody ScheduleAlarmUpdateRequest request) {
        return ResponseDto.of(scheduleAlarmService.updateScheduleAlarm(request.deviceId(), request.timings()));
    }
}
