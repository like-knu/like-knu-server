package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.collector.bus.TagoArrival;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.repository.CityBusRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service("jobCityBusService")
@RequiredArgsConstructor
public class CityBusService {

    private final CityBusRepository cityBusRepository;

    /** 정상 응답을 받은 정류장의 도착 시간을 바꾼다. 응답에 없는 버스는 비운다. 시간표를 쓰는 버스는 건드리지 않는다. */
    @Transactional
    public void updateArrivalTimes(String stopId, List<TagoArrival> arrivals, LocalDateTime collectedAt) {
        Map<String, Set<LocalTime>> arrivalTimes = arrivals.stream()
                .collect(Collectors.groupingBy(TagoArrival::routeId, Collectors.mapping(
                        arrival -> collectedAt.plusSeconds(arrival.remainingSeconds())
                                .toLocalTime()
                                .truncatedTo(ChronoUnit.SECONDS),
                        Collectors.toSet())));
        for (CityBus cityBus : cityBusRepository.findByTagoStopId(stopId)) {
            if (!Boolean.TRUE.equals(cityBus.getIsRealtime())) {
                continue;
            }
            cityBus.updateArrivalTimes(arrivalTimes.getOrDefault(cityBus.getTagoRouteId(), Set.of()), collectedAt);
        }
    }

    @Transactional
    public void updateTimetable(String cityBusId, List<LocalTime> departureTimes) {
        cityBusRepository.findById(cityBusId)
                .ifPresent(cityBus -> cityBus.updateTimetable(departureTimes));
    }

    @Scheduled(cron = "0 0 0 * * *", zone = CityBusSchedulerConfiguration.ZONE, scheduler = CityBusSchedulerConfiguration.SCHEDULER)
    @Transactional
    public void clearRealTimeBusArrivalTime() {
        cityBusRepository.findByIsRealtime(true)
                .forEach(CityBus::clearArrivalTime);
    }
}
