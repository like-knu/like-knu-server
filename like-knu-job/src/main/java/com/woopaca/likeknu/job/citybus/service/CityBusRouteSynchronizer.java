package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.collector.bus.TagoApiException;
import com.woopaca.likeknu.collector.bus.TagoBusClient;
import com.woopaca.likeknu.collector.bus.TagoCity;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.repository.RouteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 매일 새벽 전체 노선의 경유 정류장을 다시 받아 신설, 폐지, 경로 변경을 반영한다.
 */
@Slf4j
@Profile("prod")
@Component
@RequiredArgsConstructor
public class CityBusRouteSynchronizer {

    private static final ZoneId SEOUL = ZoneId.of(CityBusSchedulerConfiguration.ZONE);
    private static final int MAX_ATTEMPTS = 4;
    /** 초당 호출 제한에 걸리지 않도록 쉬는 시간 */
    private static final long REQUEST_INTERVAL_MILLIS = 200;
    private static final long RETRY_INTERVAL_MILLIS = 2_000;

    private final TagoBusClient tagoBusClient;
    private final RouteRepository routeRepository;
    private final CityBusRouteUpdater cityBusRouteUpdater;
    private final CityBusTimetableUpdater cityBusTimetableUpdater;
    private final ApplicationEventPublisher eventPublisher;

    /** 처음 배포했거나 갱신하지 못한 경로가 있으면 새벽까지 기다리지 않는다. 인증키가 없으면 바로 알린다. 정기 갱신과 겹치지 않게 같은 스레드에서 실행한다. */
    @Async(CityBusSchedulerConfiguration.SCHEDULER)
    @EventListener(ApplicationReadyEvent.class)
    public void synchronizeIfNeeded() {
        if (!tagoBusClient.isAvailable() || routeRepository.existsRouteWithoutTagoBus()) {
            synchronize();
        }
    }

    @Scheduled(cron = "0 30 3 * * *", zone = CityBusSchedulerConfiguration.ZONE, scheduler = CityBusSchedulerConfiguration.SCHEDULER)
    public void synchronize() {
        if (!tagoBusClient.isAvailable()) {
            log.error("공공데이터포털 인증키(data-go-kr.service-key)가 없어 시내버스 정보를 수집하지 않습니다.");
            return;
        }

        List<String> changes = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Campus campus : List.of(Campus.SINGWAN, Campus.CHEONAN)) {
            try {
                List<PassingBus> buses = fetchBuses(campus);
                CityBusRouteUpdatedEvent result = cityBusRouteUpdater.update(campus, buses);
                changes.addAll(result.changes());
                problems.addAll(result.problems());
                CityBusRouteUpdatedEvent timetableResult = cityBusTimetableUpdater.update(buses, LocalDate.now(SEOUL));
                changes.addAll(timetableResult.changes());
                problems.addAll(timetableResult.problems());
            } catch (TagoApiException e) {
                problems.add("%s: 노선 정보를 받지 못했어요. (%s)".formatted(campus.getName(), e.getMessage()));
            } catch (RuntimeException e) {
                // 한 캠퍼스가 실패해도 나머지 캠퍼스와 결과 알림은 계속한다.
                log.warn("시내버스 노선 갱신 실패. campus: {}", campus, e);
                problems.add("%s: 갱신하다가 오류가 났어요. 서버 로그를 확인해 주세요. (%s)"
                        .formatted(campus.getName(), e.getClass().getSimpleName()));
            }
        }

        log.info("시내버스 노선 갱신 완료. changes: {}, problems: {}", changes, problems);
        if (!changes.isEmpty() || !problems.isEmpty()) {
            eventPublisher.publishEvent(new CityBusRouteUpdatedEvent(changes, problems));
        }
    }

    /** 노선 하나라도 끝내 받지 못하면 폐지된 것으로 잘못 볼 수 있어 캠퍼스 전체를 반영하지 않는다. */
    private List<PassingBus> fetchBuses(Campus campus) {
        List<PassingBus> buses = new ArrayList<>();
        for (TagoCity city : TagoCity.of(campus)) {
            for (TagoRoute route : requestList(() -> tagoBusClient.fetchRoutes(city))) {
                if (route.routeCode().isEmpty()) {
                    continue;
                }
                buses.add(new PassingBus(city, route,
                        requestList(() -> tagoBusClient.fetchRouteStops(city, route.routeId()))));
            }
        }
        return buses;
    }

    /** 노선이나 정류장이 하나도 없을 수는 없으므로 빈 목록도 실패로 본다. */
    private <T> List<T> requestList(Supplier<List<T>> supplier) {
        for (int attempt = 1; ; attempt++) {
            sleep(attempt == 1 ? REQUEST_INTERVAL_MILLIS : RETRY_INTERVAL_MILLIS);
            try {
                List<T> result = supplier.get();
                if (result.isEmpty()) {
                    throw new TagoApiException("노선이나 정류장 목록이 비어 있음");
                }
                return result;
            } catch (TagoApiException e) {
                if (attempt == MAX_ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TagoApiException("노선 갱신이 중단됨");
        }
    }
}
