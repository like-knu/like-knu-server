package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Domain;
import com.woopaca.likeknu.RouteType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Getter
@Table(name = "route")
@Entity
public class Route extends BaseEntity {

    @Column(nullable = false)
    @Enumerated(value = EnumType.STRING)
    private RouteType routeType;

    @Column(nullable = false)
    private String departureStop;

    @Column(nullable = false)
    private String arrivalStop;

    @Column(nullable = false)
    private String origin;

    @Column(nullable = false)
    private String destination;

    @Column(nullable = false)
    @Enumerated(value = EnumType.STRING)
    private Campus campus;

    @Column(nullable = false)
    private int sequence;

    /** TAGO 정류장 코드. 없으면 버스 목록을 자동으로 갱신하지 않는다. */
    private String departureStopCode;

    /** 쉼표로 구분한 TAGO 정류장 코드. 이 중 한 곳에 서면 도착지에 가는 버스로 본다. */
    private String arrivalStopCodes;

    /** 출발 정류장이 버스의 기점이라 도착 정보 대신 시간표를 쓰는 경로 */
    @Column(nullable = false)
    private boolean isTimetable;

    @JoinTable(name = "bus_route",
            joinColumns = @JoinColumn(name = "route_id"),
            inverseJoinColumns = @JoinColumn(name = "bus_id"))
    @ManyToMany
    private List<CityBus> buses = new ArrayList<>();

    protected Route() {
        super(Domain.ROUTE);
    }

    @Builder
    protected Route(RouteType routeType, String departureStop, String arrivalStop, String origin, String destination, Campus campus) {
        this.routeType = routeType;
        this.departureStop = departureStop;
        this.arrivalStop = arrivalStop;
        this.origin = origin;
        this.destination = destination;
        this.campus = campus;
    }

    public Set<String> getArrivalStopCodeSet() {
        if (arrivalStopCodes == null) {
            return Set.of();
        }
        return Arrays.stream(arrivalStopCodes.split(","))
                .map(String::strip)
                .filter(code -> !code.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public void updateBuses(List<CityBus> buses) {
        this.buses.clear();
        this.buses.addAll(buses);
    }
}
