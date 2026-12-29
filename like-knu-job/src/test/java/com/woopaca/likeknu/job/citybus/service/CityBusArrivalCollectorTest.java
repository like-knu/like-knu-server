package com.woopaca.likeknu.job.citybus.service;

import com.woopaca.likeknu.collector.bus.TagoBusClient;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.repository.CityBusRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class CityBusArrivalCollectorTest {

    private final TagoBusClient tagoBusClient = mock(TagoBusClient.class);
    private final CityBusRepository cityBusRepository = mock(CityBusRepository.class);
    private final CityBusService cityBusService = mock(CityBusService.class);
    private final CityBusArrivalCollector collector =
            new CityBusArrivalCollector(tagoBusClient, cityBusRepository, cityBusService);

    @Test
    @DisplayName("한 정류장을 저장하지 못해도 나머지 정류장을 수집한다")
    void continueWhenOneStopFails() {
        given(cityBusRepository.findCollectTargets()).willReturn(List.of(
                CityBus.ofTago(34010, "CAB1", "CAB100", "정류장1", true),
                CityBus.ofTago(34010, "CAB1", "CAB200", "정류장2", true)));
        willThrow(new DataIntegrityViolationException("실패"))
                .given(cityBusService).updateArrivalTimes(eq("CAB100"), anyList(), any());

        // 수집하지 않는 새벽에도 확인할 수 있도록 시간 조건 없이 부른다.
        ReflectionTestUtils.invokeMethod(collector, "collectStops");

        verify(cityBusService).updateArrivalTimes(eq("CAB200"), anyList(), any());
    }
}
