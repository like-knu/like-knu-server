package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.RouteType;
import com.woopaca.likeknu.controller.dto.citybus.CityBusesResponse;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalTime;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class CityBusServiceTest {

    @InjectMocks
    private CityBusService cityBusService;

    @Mock
    private RouteRepository routeRepository;

    @Mock
    private CityBusRepository cityBusRepository;

    @Test
    @DisplayName("30분 안에 오는 버스가 많아도 빠짐없이 반환한다")
    void getAllBusesWithinRange() {
        Route route = Route.builder()
                .routeType(RouteType.INCOMING)
                .origin("터미널")
                .destination("쌍송배기")
                .campus(Campus.YESAN)
                .build();
        LocalTime now = LocalTime.now();
        List<CityBus> buses = IntStream.rangeClosed(1, 10)
                .mapToObj(number -> CityBus.builder()
                        .busNumber(String.valueOf(number))
                        .isRealtime(false)
                        .arrivalTimes(List.of(now.plusMinutes(number), now.plusMinutes(60)))
                        .build())
                .toList();
        given(routeRepository.findByCampusAndRouteType(Campus.YESAN, RouteType.INCOMING)).willReturn(List.of(route));
        given(cityBusRepository.findByRoutesContaining(route)).willReturn(buses);

        List<CityBusesResponse> responses = cityBusService.getCityBusesArrivalTime(Campus.YESAN, RouteType.INCOMING);

        assertThat(responses).singleElement()
                .satisfies(response -> assertThat(response.buses()).hasSize(10));
    }
}
