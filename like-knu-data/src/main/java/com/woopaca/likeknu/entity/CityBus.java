package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Domain;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Getter
@Table(name = "city_bus")
@Entity
public class CityBus extends BaseEntity {

    public static final Duration MINIMUM_OFFSET_MINUTES = Duration.ofMinutes(1);
    public static final Duration MAXIMUM_OFFSET_MINUTES = Duration.ofMinutes(30);
    /** 이 시간 넘게 갱신되지 않은 실시간 도착 정보는 보여 주지 않는다. */
    public static final Duration ARRIVAL_VALID_DURATION = Duration.ofMinutes(5);

    @Column(nullable = false)
    private String busNumber;

    private String busName;

    private String busColor;

    @Column(nullable = false)
    private String busStop;

    private Boolean isRealtime;

    private Integer tagoCityCode;

    private String tagoRouteId;

    private String tagoStopId;

    private LocalDateTime arrivalCollectedAt;

    @JoinTable(name = "bus_route",
            joinColumns = @JoinColumn(name = "bus_id"),
            inverseJoinColumns = @JoinColumn(name = "route_id"))
    @ManyToMany
    private List<Route> routes;

    @CollectionTable(name = "bus_time", joinColumns = @JoinColumn(name = "bus_id"))
    @Column(name = "arrival_time")
    @ElementCollection(fetch = FetchType.LAZY)
    private List<LocalTime> arrivalTimes = new ArrayList<>();

    protected CityBus() {
    }

    @Builder
    protected CityBus(String busNumber, String busName, String busColor, String busStop, Boolean isRealtime, List<LocalTime> arrivalTimes) {
        super(Domain.CITY_BUS);
        this.busNumber = busNumber;
        this.busName = busName;
        this.busColor = busColor;
        this.busStop = busStop;
        this.isRealtime = isRealtime;
        this.arrivalTimes = arrivalTimes;
    }

    public static CityBus ofTago(int cityCode, String routeId, String stopId, String busStop, boolean isRealtime) {
        CityBus cityBus = CityBus.builder()
                .busStop(busStop)
                .isRealtime(isRealtime)
                .arrivalTimes(new ArrayList<>())
                .build();
        cityBus.tagoCityCode = cityCode;
        cityBus.tagoRouteId = routeId;
        cityBus.tagoStopId = stopId;
        return cityBus;
    }

    public void updateBusInformation(String busNumber, String busName, String busColor) {
        this.busNumber = busNumber;
        this.busName = busName;
        this.busColor = busColor;
    }

    /** 실시간과 시간표 중 무엇을 쓰는지 바꾼다. 바뀌면 이전 방식으로 저장한 시간을 비운다. */
    public void changeRealtime(boolean isRealtime) {
        if (Boolean.valueOf(isRealtime).equals(this.isRealtime)) {
            return;
        }
        this.isRealtime = isRealtime;
        this.arrivalCollectedAt = null;
        this.arrivalTimes.clear();
    }

    /** 시간표이거나 최근에 수집한 도착 시간. 오래된 실시간 정보는 빈 목록이다. */
    public List<LocalTime> getAvailableArrivalTimes() {
        if (!Boolean.TRUE.equals(isRealtime)) {
            return arrivalTimes;
        }
        LocalDateTime validFrom = LocalDateTime.now().minus(ARRIVAL_VALID_DURATION);
        return arrivalCollectedAt != null && arrivalCollectedAt.isAfter(validFrom) ? arrivalTimes : List.of();
    }

    public LocalTime getEarliestArrivalTimeWithinRange() {
        LocalDateTime now = LocalDateTime.now();
        return getArrivalTimesWithinRange(now).stream()
                .min(OperatingDay.order(now.toLocalTime()))
                .orElse(null);
    }

    public LocalTime getEarliestArrivalTime() {
        LocalDateTime now = LocalDateTime.now();
        return getAvailableArrivalTimes().stream()
                .filter(arrivalTime -> OperatingDay.toDateTime(arrivalTime, now).isAfter(now))
                .min(OperatingDay.order(now.toLocalTime()))
                .orElse(null);
    }

    public List<LocalTime> getArrivalTimesWithinRange() {
        return getArrivalTimesWithinRange(LocalDateTime.now());
    }

    private List<LocalTime> getArrivalTimesWithinRange(LocalDateTime now) {
        return getAvailableArrivalTimes().stream()
                .filter(arrivalTime -> {
                    LocalDateTime arrivalDateTime = OperatingDay.toDateTime(arrivalTime, now);
                    return arrivalDateTime.isAfter(now.minus(MINIMUM_OFFSET_MINUTES))
                            && arrivalDateTime.isBefore(now.plus(MAXIMUM_OFFSET_MINUTES));
                })
                .toList();
    }

    public void updateArrivalTimes(Collection<LocalTime> arrivalTimes, LocalDateTime collectedAt) {
        this.arrivalCollectedAt = collectedAt;
        this.arrivalTimes.clear();
        this.arrivalTimes.addAll(arrivalTimes);
    }

    public void updateTimetable(Collection<LocalTime> departureTimes) {
        this.arrivalTimes.clear();
        this.arrivalTimes.addAll(departureTimes);
    }

    public void clearArrivalTime() {
        arrivalTimes.clear();
    }
}
