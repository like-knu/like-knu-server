package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.collector.bus.TagoRouteStop;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 경로마다 출발 정류장에서 도착 정류장으로 가는 버스를 다시 연결한다.
 */
@Service
@RequiredArgsConstructor
public class CityBusRouteUpdater {

    private final RouteRepository routeRepository;
    private final CityBusRepository cityBusRepository;

    @Transactional
    public CityBusRouteUpdatedEvent update(Campus campus, List<PassingBus> passingBuses) {
        Map<String, CityBus> knownBuses = cityBusRepository.findByTagoStopIdIsNotNull()
                .stream()
                .collect(Collectors.toMap(bus -> key(bus.getTagoStopId(), bus.getTagoRouteId()), Function.identity()));
        List<String> changes = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        List<Route> routes = routeRepository.findByCampusAndDepartureStopCodeIsNotNull(campus);
        Set<String> timetableBusKeys = findTimetableBusKeys(routes, passingBuses);
        for (Route route : routes) {
            String routeName = "%s → %s".formatted(route.getOrigin(), route.getDestination());
            List<CityBus> currentBuses = route.getBuses()
                    .stream()
                    .filter(bus -> bus.getTagoStopId() != null)
                    .toList();
            // 저장하면서 번호가 바뀌므로 먼저 기록한다.
            Map<String, String> currentNumbers = busNumbers(currentBuses);
            List<Match> matches = findMatches(route, passingBuses);

            // 정류장 코드가 바뀌었을 수 있으므로 버스가 하나도 없으면 기존 연결을 둔다.
            if (matches.isEmpty()) {
                problems.add("%s: 맞는 버스가 없어 기존 버스 %d개를 그대로 두었어요."
                        .formatted(routeName, currentBuses.size()));
                continue;
            }

            List<CityBus> newBuses = matches.stream()
                    .map(match -> saveBus(route, match, knownBuses, timetableBusKeys))
                    .toList();
            describeChange(routeName, currentNumbers, busNumbers(newBuses), changes);
            route.updateBuses(newBuses);
        }
        return new CityBusRouteUpdatedEvent(changes, problems);
    }

    private List<Match> findMatches(Route route, List<PassingBus> passingBuses) {
        return passingBuses.stream()
                .flatMap(bus -> bus.findDepartureStop(route.getDepartureStopCode(), route.getArrivalStopCodeSet())
                        .filter(stop -> !route.isTimetable() || bus.startsAt(stop))
                        .map(stop -> new Match(bus, stop))
                        .stream())
                .toList();
    }

    /** 기점 버스는 실시간 정보가 없으므로, 시간표 경로에 속하면 다른 경로에서도 시간표를 쓴다. */
    private Set<String> findTimetableBusKeys(List<Route> routes, List<PassingBus> passingBuses) {
        return routes.stream()
                .filter(Route::isTimetable)
                .flatMap(route -> findMatches(route, passingBuses).stream())
                .map(match -> key(match.departureStop().stopId(), match.bus().route().routeId()))
                .collect(Collectors.toSet());
    }

    private CityBus saveBus(Route route, Match match, Map<String, CityBus> knownBuses, Set<String> timetableBusKeys) {
        TagoRoute tagoRoute = match.bus().route();
        String stopId = match.departureStop().stopId();
        String key = key(stopId, tagoRoute.routeId());
        boolean isRealtime = !timetableBusKeys.contains(key);
        CityBus cityBus = knownBuses.get(key);
        if (cityBus == null) {
            cityBus = CityBus.ofTago(match.bus().city().getCode(), tagoRoute.routeId(), stopId,
                    route.getDepartureStop(), isRealtime);
        }
        cityBus.changeRealtime(isRealtime);
        cityBus.updateBusInformation(tagoRoute.busNumber(), busName(tagoRoute), match.bus().city().getBusColor());
        CityBus savedBus = cityBusRepository.save(cityBus);
        knownBuses.put(key, savedBus);
        return savedBus;
    }

    private String busName(TagoRoute route) {
        String name = "%s(%s-%s)".formatted(route.busNumber(), route.startStopName(), route.endStopName());
        return name.length() > 60 ? name.substring(0, 60) : name;
    }

    /** 노선 ID로 비교해 번호가 그대로인 노선 변경도 알린다. */
    private void describeChange(String routeName, Map<String, String> currentNumbers,
                                Map<String, String> newNumbers, List<String> changes) {
        TreeSet<String> added = findDifferentNumbers(newNumbers, currentNumbers);
        TreeSet<String> removed = findDifferentNumbers(currentNumbers, newNumbers);
        if (added.isEmpty() && removed.isEmpty()) {
            return;
        }
        TreeSet<String> changed = new TreeSet<>(added);
        changed.retainAll(removed);
        added.removeAll(changed);
        removed.removeAll(changed);
        changes.add(routeName + ":"
                + (added.isEmpty() ? "" : " 추가 " + String.join(", ", added))
                + (removed.isEmpty() ? "" : " 삭제 " + String.join(", ", removed))
                + (changed.isEmpty() ? "" : " 변경 " + String.join(", ", changed)));
    }

    private TreeSet<String> findDifferentNumbers(Map<String, String> numbers, Map<String, String> others) {
        return numbers.entrySet()
                .stream()
                .filter(entry -> !entry.getValue().equals(others.get(entry.getKey())))
                .map(Map.Entry::getValue)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /** 노선 ID별 버스 번호 */
    private Map<String, String> busNumbers(List<CityBus> buses) {
        return buses.stream()
                .collect(Collectors.toMap(CityBus::getTagoRouteId, CityBus::getBusNumber, (first, second) -> first));
    }

    private String key(String stopId, String routeId) {
        return stopId + "/" + routeId;
    }

    private record Match(PassingBus bus, TagoRouteStop departureStop) {
    }
}
