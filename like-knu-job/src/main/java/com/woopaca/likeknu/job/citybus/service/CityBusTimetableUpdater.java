package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.collector.bus.BusTimetable;
import com.woopaca.likeknu.collector.bus.BusTimetableException;
import com.woopaca.likeknu.collector.bus.BusTimetableClient;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.OperatingDay;
import com.woopaca.likeknu.repository.CityBusRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 기점을 출발하는 버스의 시간표를 갱신한다. 확인되지 않은 시간표는 반영하지 않고 기존 시간표를 둔다.
 */
@Component
@RequiredArgsConstructor
public class CityBusTimetableUpdater {

    /** TAGO의 첫차, 막차와 이만큼까지는 달라도 같은 시간표로 본다. */
    private static final Duration ALLOWED_DIFFERENCE = Duration.ofMinutes(10);
    /** 0시가 넘은 출발은 막차 쪽으로 본다. */
    private static final Comparator<LocalTime> OPERATING_ORDER = OperatingDay.order(LocalTime.NOON);

    private final CityBusRepository cityBusRepository;
    private final List<BusTimetableClient> timetableClients;
    private final CityBusService cityBusService;

    /** @param today 평일과 시간이 다른 노선을 날마다 알리지 않기 위한 기준 날짜 */
    public CityBusRouteUpdatedEvent update(List<PassingBus> passingBuses, LocalDate today) {
        Map<String, TagoRoute> tagoRoutes = passingBuses.stream()
                .map(PassingBus::route)
                .collect(Collectors.toMap(TagoRoute::routeId, Function.identity(), (first, second) -> first));
        List<String> changes = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        for (CityBus cityBus : cityBusRepository.findTimetableTargets()) {
            TagoRoute tagoRoute = tagoRoutes.get(cityBus.getTagoRouteId());
            if (tagoRoute == null) {
                continue;
            }
            String name = "%s %s번 시간표".formatted(cityBus.getBusStop(), cityBus.getBusNumber());
            try {
                BusTimetable timetable = findClient(cityBus.getTagoCityCode()).fetchTimetable(tagoRoute);
                List<LocalTime> newTimes = timetable.weekdayTimes();
                List<LocalTime> currentTimes = cityBus.getArrivalTimes();
                validate(newTimes, currentTimes, tagoRoute);

                boolean isChanged = !new TreeSet<>(newTimes).equals(new TreeSet<>(currentTimes));
                List<String> differentDays = timetable.findDifferentDays();
                if (!differentDays.isEmpty() && (isChanged || today.getDayOfWeek() == DayOfWeek.MONDAY)) {
                    problems.add("%s: %s 시간이 평일과 달라요. 앱에는 평일 시간만 보여요."
                            .formatted(name, String.join(", ", differentDays)));
                }
                if (isChanged) {
                    cityBusService.updateTimetable(cityBus.getId(), newTimes);
                    changes.add("%s: %d회 → %d회 (첫차 %s, 막차 %s)".formatted(name, currentTimes.size(),
                            newTimes.size(), firstTime(newTimes), lastTime(newTimes)));
                }
            } catch (BusTimetableException e) {
                problems.add("%s: 기존 시간표를 유지했어요. (%s)".formatted(name, e.getMessage()));
            }
        }
        return new CityBusRouteUpdatedEvent(changes, problems);
    }

    private BusTimetableClient findClient(int cityCode) {
        return timetableClients.stream()
                .filter(client -> client.city().getCode() == cityCode)
                .findFirst()
                .orElseThrow(() -> new BusTimetableException("시간표를 제공하는 곳이 없음"));
    }

    private void validate(List<LocalTime> newTimes, List<LocalTime> currentTimes, TagoRoute route) {
        if (newTimes.isEmpty()) {
            throw new BusTimetableException("시간표가 비어 있음");
        }
        // 첫차와 막차를 모두 확인할 수 있으면 횟수가 크게 줄어도 실제 변경으로 본다.
        boolean isVerifiable = route.firstTime() != null && route.lastTime() != null;
        if (!isVerifiable && newTimes.size() * 2 < currentTimes.size()) {
            throw new BusTimetableException("%d회에서 %d회로 줄어듦".formatted(currentTimes.size(), newTimes.size()));
        }
        validateTime("첫차", firstTime(newTimes), route.firstTime());
        validateTime("막차", lastTime(newTimes), route.lastTime());
    }

    private LocalTime firstTime(List<LocalTime> times) {
        return Collections.min(times, OPERATING_ORDER);
    }

    private LocalTime lastTime(List<LocalTime> times) {
        return Collections.max(times, OPERATING_ORDER);
    }

    private void validateTime(String name, LocalTime time, LocalTime tagoTime) {
        if (tagoTime == null) {
            return;
        }
        // 23시 55분과 0시의 차이는 5분이다.
        Duration difference = Duration.between(time, tagoTime).abs();
        Duration overMidnight = Duration.ofDays(1).minus(difference);
        if (difference.compareTo(ALLOWED_DIFFERENCE) > 0 && overMidnight.compareTo(ALLOWED_DIFFERENCE) > 0) {
            throw new BusTimetableException("%s가 국토교통부 정보와 다름: %s, %s".formatted(name, time, tagoTime));
        }
    }
}
