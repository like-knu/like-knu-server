package com.woopaca.likeknu.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class OperatingDayTest {

    @Test
    @DisplayName("자정을 넘긴 시간까지 남은 시간과 순서를 계산한다")
    void overMidnight() {
        LocalTime now = LocalTime.of(23, 55);

        assertThat(OperatingDay.remainingMinutes(LocalTime.of(0, 2), now)).isEqualTo(7);
        assertThat(OperatingDay.remainingMinutes(LocalTime.of(6, 0), now)).isNegative();
        assertThat(Stream.of(LocalTime.of(0, 2), LocalTime.of(23, 57)).sorted(OperatingDay.order(now)))
                .containsExactly(LocalTime.of(23, 57), LocalTime.of(0, 2));
        assertThat(OperatingDay.remainingMinutes(LocalTime.of(0, 2), LocalTime.of(0, 1))).isEqualTo(1);
    }

    @Test
    @DisplayName("23시 30분 이후에도 30분 안에 오는 버스를 찾는다")
    void findArrivalsWithinRangeBeforeMidnight() {
        CityBus cityBus = CityBus.ofTago(34010, "CAB1", "CAB100", "정류장", false);
        cityBus.updateTimetable(List.of(LocalTime.of(6, 0), LocalTime.of(23, 45), LocalTime.of(0, 5), LocalTime.of(0, 20)));

        List<LocalTime> arrivalTimes = ReflectionTestUtils.invokeMethod(cityBus, "getArrivalTimesWithinRange",
                LocalDateTime.of(2026, 12, 29, 23, 40));

        assertThat(arrivalTimes).containsExactly(LocalTime.of(23, 45), LocalTime.of(0, 5));
    }
}
