package com.woopaca.likeknu.controller.dto.shuttlebus;

import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.entity.ShuttlePeriod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("셔틀버스 운행 기간 테스트")
class ShuttleOperationResponseTest {

    private static final LocalDate END_DATE = LocalDate.of(2026, 12, 18);
    private static final LocalDate NEXT_START_DATE = LocalDate.of(2027, 3, 2);
    private static final ShuttlePeriod SECOND = new ShuttlePeriod(ShuttleType.SCHOOL_BUS, LocalDate.of(2026, 9, 1), END_DATE, "2학기");
    private static final ShuttlePeriod FIRST = new ShuttlePeriod(ShuttleType.SCHOOL_BUS, NEXT_START_DATE, LocalDate.of(2027, 6, 17), "1학기");

    @DisplayName("운행 기간이 없으면 운행하는 것으로 본다")
    @Test
    void should_operate_when_periodIsUnknown() {
        assertThat(ShuttleOperationResponse.of(List.of(), END_DATE, END_DATE).isOperating()).isTrue();
    }

    @DisplayName("종료일에 출발하는 버스까지 운행한다")
    @Test
    void should_operate_until_endDate() {
        assertThat(ShuttleOperationResponse.of(List.of(SECOND), END_DATE, END_DATE).isOperating()).isTrue();
    }

    @DisplayName("기간 안에 남은 버스가 없어도 종료일까지는 방학으로 보지 않는다")
    @Test
    void should_operateWithoutNextDeparture_until_endDate() {
        ShuttleOperationResponse operation = ShuttleOperationResponse.of(List.of(SECOND), END_DATE.plusDays(3), END_DATE.minusDays(3));

        assertThat(operation).isEqualTo(new ShuttleOperationResponse(true, false, "2학기", SECOND.getStartDate(), END_DATE, null));
        assertThat(ShuttleOperationResponse.of(List.of(SECOND), END_DATE.plusDays(3), END_DATE).isOperating()).isTrue();
    }

    @DisplayName("종료일 다음 날부터 방학이다")
    @Test
    void should_end_after_endDate() {
        ShuttleOperationResponse operation = ShuttleOperationResponse.of(List.of(SECOND), END_DATE.plusDays(3), END_DATE.plusDays(1));

        assertThat(operation.isOperating()).isFalse();
    }

    @DisplayName("방학에는 지난 학기와 다음 시작일을 알려준다")
    @Test
    void should_return_lastPeriodAndNextStartDate_when_vacation() {
        LocalDate today = LocalDate.of(2026, 12, 30);

        ShuttleOperationResponse operation = ShuttleOperationResponse.of(List.of(FIRST, SECOND), today.plusDays(1), today);

        assertThat(operation).isEqualTo(new ShuttleOperationResponse(false, false, "2학기", SECOND.getStartDate(), END_DATE, NEXT_START_DATE));
    }

    @DisplayName("시작일 전날에는 다음 날 출발하는 버스를 운행한다")
    @Test
    void should_operate_when_nextDepartureIsStartDate() {
        ShuttleOperationResponse operation = ShuttleOperationResponse.of(List.of(SECOND, FIRST), NEXT_START_DATE, NEXT_START_DATE.minusDays(1));

        assertThat(operation.isOperating()).isTrue();
        assertThat(operation.periodName()).isEqualTo("1학기");
    }
}
