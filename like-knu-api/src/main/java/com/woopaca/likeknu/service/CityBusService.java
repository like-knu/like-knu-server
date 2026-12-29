package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.RouteType;
import com.woopaca.likeknu.controller.dto.citybus.CityBusRoutesResponse;
import com.woopaca.likeknu.controller.dto.citybus.CityBusesArrivalTimeResponse;
import com.woopaca.likeknu.controller.dto.citybus.CityBusesResponse;
import com.woopaca.likeknu.controller.dto.citybus.MainCityBusResponse;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.OperatingDay;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
public class CityBusService {

    private static final int MAX_MAIN_ROUTES_SIZE = 3;
    private static final int MAX_ARRIVAL_TIMES_SIZE = 5;

    private final RouteRepository routeRepository;
    private final CityBusRepository cityBusRepository;

    public CityBusService(RouteRepository routeRepository, CityBusRepository cityBusRepository) {
        this.routeRepository = routeRepository;
        this.cityBusRepository = cityBusRepository;
    }

    /**
     * 학교에서 출발하거나 돌아오는 경로 중 가장 금방 도착하는 시내버스 정보
     *
     * @param campus 캠퍼스
     * @return 캠퍼스별 학교에서 출발하거나 돌아오는 경로의 가장 빠른 시내버스 목록
     */
    public List<MainCityBusResponse> earliestArriveCityBuses(Campus campus) {
        RouteType routeType = RouteType.determineRouteType(LocalTime.now());
        return routeRepository.findByCampus(campus)
                .stream()
                .filter(route -> route.getRouteType().equals(routeType))
                .sorted(Comparator.comparing(Route::getSequence))
                .map(this::generateMainCityBusResponse)
                .limit(MAX_MAIN_ROUTES_SIZE)
                .toList();
    }

    private MainCityBusResponse generateMainCityBusResponse(Route route) {
        return findEarliestCityBus(cityBusRepository.findByRoutesContaining(route))
                .map(earliestCityBus -> MainCityBusResponse.of(route, earliestCityBus))
                .orElse(MainCityBusResponse.empty(route));
    }

    private Optional<CityBus> findEarliestCityBus(List<CityBus> buses) {
        return buses.stream()
                .filter(cityBus -> cityBus.getEarliestArrivalTimeWithinRange() != null)
                .min(Comparator.comparing(CityBus::getEarliestArrivalTimeWithinRange, OperatingDay.order(LocalTime.now())));
    }

    /**
     * 특정 경로의 시내버스 도착 시간 조회
     *
     * @param campus    캠퍼스
     * @param routeType 경로 종류(들어오는 거, 나가는 거)
     * @return 특정 경로의 시내버스 도착 시간 목록
     */
    public List<CityBusesResponse> getCityBusesArrivalTime(Campus campus, RouteType routeType) {
        return routeRepository.findByCampusAndRouteType(campus, routeType)
                .stream()
                .sorted(Comparator.comparing(Route::getSequence))
                .map(this::generateCityBusesResponse)
                .toList();
    }

    private CityBusesResponse generateCityBusesResponse(Route route) {
        LocalTime currentTime = LocalTime.now();
        List<CityBusesArrivalTimeResponse> cityBusesArrivalTime = cityBusRepository.findByRoutesContaining(route)
                .stream()
                .flatMap(cityBus -> cityBus.getArrivalTimesWithinRange()
                        .stream()
                        .map(arrivalTime -> CityBusesArrivalTimeResponse.of(cityBus, arrivalTime, currentTime)))
                .sorted(Comparator.comparing(CityBusesArrivalTimeResponse::arrivalAt, OperatingDay.order(LocalTime.now())))
                .limit(MAX_ARRIVAL_TIMES_SIZE)
                .toList();
        return CityBusesResponse.of(route, cityBusesArrivalTime);
    }

    /**
     * 특정 경로의 시내버스 도착 시간 조회
     * @param routeId 경로 ID
     * @return 특정 경로의 시내버스 도착 시간 목록
     */
    public CityBusesResponse getCityBusesArrivalTime(String routeId) {
        Route route = routeRepository.findById(routeId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 경로입니다."));
        List<CityBusesArrivalTimeResponse> list = cityBusRepository.findByRoutesContaining(route)
                .stream()
                .flatMap(cityBus -> cityBus.getAvailableArrivalTimes()
                        .stream()
                        .map(arrivalTime -> CityBusesArrivalTimeResponse.of(cityBus, arrivalTime, LocalTime.now())))
                .sorted(Comparator.comparing(CityBusesArrivalTimeResponse::arrivalAt, OperatingDay.order(LocalTime.now())))
                .toList();
        return CityBusesResponse.of(route, list);
    }

    /**
     * 캠퍼스별 시내버스 경로 목록 조회
     */
    public List<CityBusRoutesResponse> getRouteList(Campus campus) {
        return routeRepository.findByCampus(campus)
                .stream()
                .sorted(Comparator.comparing(Route::getSequence))
                .map(route -> {
                    LocalTime nextArrivalTime = cityBusRepository.findByRoutesContaining(route)
                            .stream()
                            .map(CityBus::getEarliestArrivalTime)
                            .filter(Objects::nonNull)
                            .min(OperatingDay.order(LocalTime.now()))
                            .orElse(null);
                    return CityBusRoutesResponse.of(route, nextArrivalTime);
                })
                .toList();
    }
}
