package com.woopaca.likeknu.controller.dto.shuttlebus;

import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import lombok.Builder;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * @param nextDepartureTime 출발 시각 목록을 모르는 이전 버전 앱에 보여 줄 문구
 * @param departureTimes    하루 동안 첫 정류장에서 출발하는 시각
 */
@Builder
public record ShuttleListResponse(String shuttleId, String shuttleName, String origin, String destination, String note,
                                  String nextDepartureTime, ShuttleType shuttleType, Set<DayOfWeek> operatingDays,
                                  List<String> departureTimes, ShuttleOperationResponse operation) {

    private static final String ROUTE_NAME_DELIMITER = " → ";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    public static ShuttleListResponse of(Shuttle shuttle, String nextDepartureTime, ShuttleOperationResponse operation) {
        String origin = shuttle.getOrigin();
        String destination = shuttle.getDestination();
        return ShuttleListResponse.builder()
                .shuttleId(shuttle.getId())
                .shuttleName(String.join(ROUTE_NAME_DELIMITER, origin, destination))
                .origin(origin)
                .destination(destination)
                .note(shuttle.getNote())
                .nextDepartureTime(nextDepartureTime)
                .shuttleType(shuttle.getShuttleType())
                .operatingDays(shuttle.getOperatingDays())
                .departureTimes(shuttle.getShuttleBuses()
                        .stream()
                        .map(ShuttleBus::getDepartureTime)
                        .sorted()
                        .map(TIME_FORMAT::format)
                        .toList())
                .operation(operation)
                .build();
    }
}
