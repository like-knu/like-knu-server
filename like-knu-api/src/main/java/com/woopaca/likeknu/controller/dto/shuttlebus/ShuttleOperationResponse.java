package com.woopaca.likeknu.controller.dto.shuttlebus;

import com.woopaca.likeknu.entity.ShuttlePeriod;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * @param isOperating      오늘이나 다음 버스의 출발일이 운행 기간 안인지 여부
 * @param hasNextDeparture 다음 버스가 운행 기간 안에 출발하는지 여부. 학기가 끝나기 전에 노선의 마지막 버스가 떠나면 false
 * @param periodName       운행 중이거나 마지막으로 운행한 학기. 알 수 없으면 null
 * @param startDate        그 학기의 운행 시작일
 * @param endDate          그 학기의 운행 종료일
 * @param nextStartDate    다음 학기의 운행 시작일. 아직 모르면 null
 */
public record ShuttleOperationResponse(boolean isOperating, boolean hasNextDeparture, String periodName,
                                       LocalDate startDate, LocalDate endDate, LocalDate nextStartDate) {

    /**
     * 운행 기간을 등록하지 않았으면 운행하는 것으로 본다.
     *
     * @param periods 같은 종류의 셔틀버스를 운행하는 기간
     */
    public static ShuttleOperationResponse of(List<ShuttlePeriod> periods, LocalDate nextDepartureDate, LocalDate today) {
        if (periods.isEmpty()) {
            return new ShuttleOperationResponse(true, true, null, null, null, null);
        }

        LocalDate nextStartDate = periods.stream()
                .map(ShuttlePeriod::getStartDate)
                .filter(startDate -> startDate.isAfter(today))
                .min(Comparator.naturalOrder())
                .orElse(null);
        Optional<ShuttlePeriod> nextPeriod = findPeriod(periods, nextDepartureDate);
        Optional<ShuttlePeriod> operatingPeriod = findPeriod(periods, today).or(() -> nextPeriod);
        ShuttlePeriod period = operatingPeriod.or(() -> periods.stream()
                        .filter(past -> past.getEndDate().isBefore(today))
                        .max(Comparator.comparing(ShuttlePeriod::getEndDate)))
                .orElse(null);
        return new ShuttleOperationResponse(operatingPeriod.isPresent(), nextPeriod.isPresent(),
                period == null ? null : period.getName(),
                period == null ? null : period.getStartDate(),
                period == null ? null : period.getEndDate(),
                nextStartDate);
    }

    private static Optional<ShuttlePeriod> findPeriod(List<ShuttlePeriod> periods, LocalDate date) {
        return periods.stream()
                .filter(period -> period.contains(date))
                .findFirst();
    }
}
