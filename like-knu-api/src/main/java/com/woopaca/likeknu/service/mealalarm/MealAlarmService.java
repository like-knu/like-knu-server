package com.woopaca.likeknu.service.mealalarm;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.controller.dto.mealalarm.MealAlarmResponse;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.MealAlarm;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.MealAlarmRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class MealAlarmService {

    /** 알림을 받을 수 있는 끼니. 아침은 이른 시간 알림의 부담이 커서 제공하지 않는다. */
    private static final List<MealType> ALARM_MEAL_TYPES = List.of(MealType.LUNCH, MealType.DINNER);

    private final MealAlarmRepository mealAlarmRepository;
    private final DeviceRepository deviceRepository;
    private final CafeteriaRepository cafeteriaRepository;

    public static List<MealType> alarmMealTypesOf(Cafeteria cafeteria) {
        return ALARM_MEAL_TYPES.stream()
                .filter(cafeteria::serves)
                .toList();
    }

    public MealAlarmResponse getMealAlarm(String deviceId) {
        return MealAlarmResponse.from(mealAlarmRepository.findAllByDeviceId(deviceId));
    }

    /**
     * 구독을 요청한 상태로 맞춘다. mealTypes가 비어 있으면 구독을 해제한다.
     */
    @Transactional
    public MealAlarmResponse updateMealAlarm(String deviceId, String cafeteriaId, Set<MealType> mealTypes) {
        Set<MealType> requested = mealTypes == null ? Set.of() : mealTypes;
        Map<MealType, MealAlarm> existing = mealAlarmRepository.findAllByDeviceId(deviceId)
                .stream()
                .collect(Collectors.toMap(MealAlarm::getMealType, Function.identity()));

        existing.values()
                .stream()
                .filter(alarm -> !requested.contains(alarm.getMealType()))
                .forEach(mealAlarmRepository::delete);
        if (requested.isEmpty()) {
            return MealAlarmResponse.from(List.of());
        }

        Device device = findDevice(deviceId);
        Cafeteria cafeteria = findCafeteria(cafeteriaId);
        if (!alarmMealTypesOf(cafeteria).containsAll(requested)) {
            throw new BusinessException("선택한 식당에서는 받을 수 없는 시간이에요.");
        }

        List<MealAlarm> updated = requested.stream()
                .sorted()
                .map(mealType -> {
                    MealAlarm alarm = existing.get(mealType);
                    if (alarm == null) {
                        return mealAlarmRepository.save(new MealAlarm(device, mealType, cafeteria));
                    }
                    alarm.changeCafeteria(cafeteria);
                    return alarm;
                })
                .toList();
        return MealAlarmResponse.from(updated);
    }

    private Device findDevice(String deviceId) {
        if (!StringUtils.hasText(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요."));
    }

    private Cafeteria findCafeteria(String cafeteriaId) {
        if (!StringUtils.hasText(cafeteriaId)) {
            throw new BusinessException("식당을 선택해 주세요.");
        }
        return cafeteriaRepository.findById(cafeteriaId)
                .orElseThrow(() -> new BusinessException("존재하지 않는 식당이에요."));
    }
}
