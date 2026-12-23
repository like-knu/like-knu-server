package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.controller.dto.base.ResponseDto;
import com.woopaca.likeknu.controller.dto.mealalarm.MealAlarmResponse;
import com.woopaca.likeknu.controller.dto.mealalarm.MealAlarmUpdateRequest;
import com.woopaca.likeknu.service.mealalarm.MealAlarmService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meal-alarms")
@RequiredArgsConstructor
public class MealAlarmController {

    private final MealAlarmService mealAlarmService;

    @GetMapping
    public ResponseDto<MealAlarmResponse> getMealAlarm(@RequestParam("deviceId") String deviceId) {
        return ResponseDto.of(mealAlarmService.getMealAlarm(deviceId));
    }

    @PutMapping
    public ResponseDto<MealAlarmResponse> updateMealAlarm(@RequestBody MealAlarmUpdateRequest request) {
        return ResponseDto.of(mealAlarmService.updateMealAlarm(
                request.deviceId(), request.cafeteriaId(), request.mealTypes()));
    }
}
