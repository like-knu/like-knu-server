package com.woopaca.likeknu.service.schedulealarm;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedulealarm.ScheduleAlarmResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.ScheduleAlarm;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.ScheduleAlarmRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ScheduleAlarmService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int UPCOMING_LIMIT = 3;

    private final ScheduleAlarmRepository scheduleAlarmRepository;
    private final DeviceRepository deviceRepository;
    private final ScheduleAlarmCalendarFinder scheduleAlarmCalendarFinder;

    public ScheduleAlarmResponse getScheduleAlarm(String deviceId) {
        return ScheduleAlarmResponse.from(scheduleAlarmRepository.findAllByDevice_Id(deviceId)
                .stream()
                .map(ScheduleAlarm::getTiming)
                .toList());
    }

    /**
     * 어떤 일정을 알려주는지 안내할 수 있도록 앞으로 알릴 일정을 조회한다.
     */
    public List<ScheduleDto> getUpcomingSchedules() {
        return scheduleAlarmCalendarFinder.findUpcoming(LocalDate.now(SEOUL), UPCOMING_LIMIT)
                .stream()
                .map(calendar -> new ScheduleDto(calendar.getId(), ScheduleAlarmMessage.nameOf(calendar),
                        calendar.getStartDate(), calendar.getEndDate()))
                .toList();
    }

    /**
     * 알림 받을 시점을 요청한 상태로 맞춘다. timings가 비어 있으면 알림을 해제한다.
     */
    @Transactional
    public ScheduleAlarmResponse updateScheduleAlarm(String deviceId, Set<ScheduleAlarmTiming> timings) {
        Device device = findDevice(deviceId);
        Set<ScheduleAlarmTiming> requested = timings == null ? Set.of() : timings;
        List<ScheduleAlarm> existing = scheduleAlarmRepository.findAllByDevice_Id(deviceId);
        Set<ScheduleAlarmTiming> existingTimings = existing.stream()
                .map(ScheduleAlarm::getTiming)
                .collect(Collectors.toSet());

        scheduleAlarmRepository.deleteAll(existing.stream()
                .filter(alarm -> !requested.contains(alarm.getTiming()))
                .toList());
        scheduleAlarmRepository.saveAll(requested.stream()
                .filter(timing -> !existingTimings.contains(timing))
                .map(timing -> new ScheduleAlarm(device, timing))
                .toList());
        return ScheduleAlarmResponse.from(requested);
    }

    private Device findDevice(String deviceId) {
        if (!StringUtils.hasText(deviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요."));
    }
}
