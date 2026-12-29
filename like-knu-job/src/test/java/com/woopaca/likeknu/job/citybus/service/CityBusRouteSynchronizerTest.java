package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.collector.bus.TagoBusClient;
import com.woopaca.likeknu.collector.bus.TagoCity;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.collector.bus.TagoRouteStop;
import com.woopaca.likeknu.repository.RouteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(OutputCaptureExtension.class)
class CityBusRouteSynchronizerTest {

    private static final CityBusRouteUpdatedEvent NO_CHANGE = new CityBusRouteUpdatedEvent(List.of(), List.of());

    private final TagoBusClient tagoBusClient = mock(TagoBusClient.class);
    private final RouteRepository routeRepository = mock(RouteRepository.class);
    private final CityBusRouteUpdater routeUpdater = mock(CityBusRouteUpdater.class);
    private final CityBusTimetableUpdater timetableUpdater = mock(CityBusTimetableUpdater.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final CityBusRouteSynchronizer synchronizer = new CityBusRouteSynchronizer(tagoBusClient,
            routeRepository, routeUpdater, timetableUpdater, eventPublisher);

    @BeforeEach
    void setUp() {
        given(tagoBusClient.isAvailable()).willReturn(true);
        given(tagoBusClient.fetchRoutes(any()))
                .willReturn(List.of(new TagoRoute("CAB1", "1", "기점", "종점", null, null)));
        given(tagoBusClient.fetchRouteStops(any(), any()))
                .willReturn(List.of(new TagoRouteStop("CAB100", "정류장", 1)));
        given(routeUpdater.update(any(), anyList())).willReturn(NO_CHANGE);
        given(timetableUpdater.update(anyList(), any())).willReturn(NO_CHANGE);
    }

    @Test
    @DisplayName("한 캠퍼스를 저장하지 못해도 나머지를 갱신하고 문제를 알린다")
    void continueWhenOneCampusFails() {
        given(routeUpdater.update(eq(Campus.SINGWAN), anyList())).willThrow(new DataIntegrityViolationException("실패"));

        synchronizer.synchronize();

        verify(routeUpdater).update(eq(Campus.CHEONAN), anyList());
        ArgumentCaptor<CityBusRouteUpdatedEvent> event = ArgumentCaptor.forClass(CityBusRouteUpdatedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().problems()).singleElement().asString().contains("DataIntegrityViolationException");
    }

    @Test
    @DisplayName("빈 목록을 받으면 노선이 없어진 것으로 보지 않고 다시 요청한다")
    void retryWhenListIsEmpty() {
        given(tagoBusClient.fetchRoutes(TagoCity.SEJONG))
                .willReturn(List.of())
                .willReturn(List.of(new TagoRoute("SJB1", "550", "기점", "종점", null, null)));

        synchronizer.synchronize();

        verify(tagoBusClient, times(2)).fetchRoutes(TagoCity.SEJONG);
        verify(routeUpdater).update(eq(Campus.SINGWAN), anyList());
    }

    @Test
    @DisplayName("인증키가 없으면 시작할 때 Slack으로 가는 ERROR 로그를 남긴다")
    void reportMissingKey(CapturedOutput output) {
        given(tagoBusClient.isAvailable()).willReturn(false);

        synchronizer.synchronizeIfNeeded();

        assertThat(output).containsPattern("ERROR.*data-go-kr.service-key");
        verify(routeUpdater, never()).update(any(), anyList());
    }

    @Test
    @DisplayName("시작할 때 갱신하지 못한 경로가 있을 때만 갱신한다")
    void synchronizeOnlyWhenNeeded() {
        synchronizer.synchronizeIfNeeded();
        verify(routeUpdater, never()).update(any(), anyList());

        given(routeRepository.existsRouteWithoutTagoBus()).willReturn(true);
        synchronizer.synchronizeIfNeeded();
        verify(routeUpdater).update(eq(Campus.CHEONAN), anyList());
    }
}
