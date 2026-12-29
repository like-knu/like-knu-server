package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.collector.bus.TagoApiException;
import com.woopaca.likeknu.collector.bus.TagoArrival;
import com.woopaca.likeknu.collector.bus.TagoBusClient;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.repository.CityBusRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 도착 정보를 주기적으로 받아 저장한다. 하루 호출 한도를 나눠 쓰지 않도록 운영 서버에서만 실행한다.
 */
@Slf4j
@Profile("prod")
@Component
@RequiredArgsConstructor
public class CityBusArrivalCollector {

    private static final LocalTime START_TIME = LocalTime.of(6, 0);
    /** 모든 정류장이 이만큼(약 15분) 연속으로 실패하면 한 번만 알린다. */
    private static final int FAILURE_ALERT_COUNT = 30;

    private final TagoBusClient tagoBusClient;
    private final CityBusRepository cityBusRepository;
    private final CityBusService cityBusService;

    private int consecutiveFailures;

    @Scheduled(initialDelay = 30, fixedDelayString = "${city-bus.collect-interval-seconds:30}",
            timeUnit = TimeUnit.SECONDS, scheduler = CityBusSchedulerConfiguration.SCHEDULER)
    public void collect() {
        if (!tagoBusClient.isAvailable() || LocalTime.now().isBefore(START_TIME)) {
            return;
        }
        collectStops();
    }

    private void collectStops() {
        List<Stop> stops = cityBusRepository.findCollectTargets()
                .stream()
                .map(Stop::from)
                .distinct()
                .toList();
        long succeeded = stops.stream()
                .filter(this::collectStop)
                .count();
        if (!stops.isEmpty()) {
            checkFailure(succeeded == 0);
        }
    }

    /** 실패하면 직전 정보를 그대로 둔다. 오래되면 조회할 때 숨겨진다. */
    private boolean collectStop(Stop stop) {
        try {
            List<TagoArrival> arrivals = tagoBusClient.fetchArrivals(stop.cityCode(), stop.stopId());
            cityBusService.updateArrivalTimes(stop.stopId(), arrivals, LocalDateTime.now());
            return true;
        } catch (TagoApiException e) {
            log.warn("시내버스 도착 정보 수집 실패. stopId: {}, reason: {}", stop.stopId(), e.getMessage());
            return false;
        } catch (RuntimeException e) {
            // 한 정류장을 저장하지 못해도 나머지 정류장은 계속 수집한다.
            log.warn("시내버스 도착 정보 저장 실패. stopId: {}", stop.stopId(), e);
            return false;
        }
    }

    private void checkFailure(boolean failed) {
        consecutiveFailures = failed ? consecutiveFailures + 1 : 0;
        if (consecutiveFailures == FAILURE_ALERT_COUNT) {
            log.error("시내버스 도착 정보를 {}번 연속으로 수집하지 못했습니다. 호출 한도와 인증키, 서버 로그를 확인해 주세요.", FAILURE_ALERT_COUNT);
        }
    }

    private record Stop(int cityCode, String stopId) {

        private static Stop from(CityBus cityBus) {
            return new Stop(cityBus.getTagoCityCode(), cityBus.getTagoStopId());
        }
    }
}
