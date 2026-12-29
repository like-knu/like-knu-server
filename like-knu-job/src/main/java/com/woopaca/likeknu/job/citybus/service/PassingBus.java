package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.collector.bus.TagoCity;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.collector.bus.TagoRouteStop;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * TAGO 노선 하나와 그 노선이 서는 정류장 목록
 */
public record PassingBus(TagoCity city, TagoRoute route, List<TagoRouteStop> stops) {

    /** 출발 정류장에 선 뒤 도착 정류장 중 한 곳에 서면 그 출발 정류장을 돌려준다. */
    public Optional<TagoRouteStop> findDepartureStop(String departureStopCode, Set<String> arrivalStopCodes) {
        int lastArrivalOrder = stops.stream()
                .filter(stop -> arrivalStopCodes.contains(stop.stopCode()))
                .mapToInt(TagoRouteStop::order)
                .max()
                .orElse(-1);
        return stops.stream()
                .filter(stop -> stop.stopCode().equals(departureStopCode))
                .filter(stop -> stop.order() < lastArrivalOrder)
                .findFirst();
    }

    /** 기점 여부 */
    public boolean startsAt(TagoRouteStop departureStop) {
        return stops.stream()
                .noneMatch(stop -> stop.order() < departureStop.order());
    }
}
