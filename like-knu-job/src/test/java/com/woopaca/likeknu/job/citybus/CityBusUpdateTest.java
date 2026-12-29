package com.woopaca.likeknu.job.citybus;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.RouteType;
import com.woopaca.likeknu.collector.bus.BusTimetable;
import com.woopaca.likeknu.collector.bus.BusTimetableException;
import com.woopaca.likeknu.collector.bus.CheonanTimetableClient;
import com.woopaca.likeknu.collector.bus.TagoArrival;
import com.woopaca.likeknu.collector.bus.TagoCity;
import com.woopaca.likeknu.collector.bus.TagoRoute;
import com.woopaca.likeknu.collector.bus.TagoRouteStop;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.job.citybus.service.CityBusRouteUpdatedEvent;
import com.woopaca.likeknu.job.citybus.service.CityBusRouteUpdater;
import com.woopaca.likeknu.job.citybus.service.CityBusService;
import com.woopaca.likeknu.job.citybus.service.CityBusTimetableUpdater;
import com.woopaca.likeknu.job.citybus.service.PassingBus;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * 운영 환경처럼 트랜잭션 없이 호출되는 상황을 검증한다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
@Import({CityBusRouteUpdater.class, CityBusService.class, CityBusTimetableUpdater.class})
class CityBusUpdateTest {

    private static final String DEPARTURE = "100";
    private static final String ARRIVAL = "200";
    private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 29);

    @SpringBootApplication
    @EntityScan(basePackageClasses = CityBus.class)
    @EnableJpaRepositories(basePackageClasses = CityBusRepository.class)
    static class TestConfig {
    }

    @Autowired
    private CityBusRouteUpdater updater;
    @Autowired
    private CityBusService cityBusService;
    @Autowired
    private CityBusRepository cityBusRepository;
    @Autowired
    private RouteRepository routeRepository;

    @Autowired
    private CityBusTimetableUpdater timetableUpdater;
    @MockitoBean
    private CheonanTimetableClient timetableClient;

    @BeforeEach
    void setUp() {
        given(timetableClient.city()).willReturn(TagoCity.CHEONAN);
        Route route = Route.builder()
                .routeType(RouteType.OUTGOING)
                .departureStop("공주대공과대학")
                .arrivalStop("두정역")
                .origin("공주대")
                .destination("두정역")
                .campus(Campus.CHEONAN)
                .build();
        ReflectionTestUtils.setField(route, "id", "route_1");
        ReflectionTestUtils.setField(route, "departureStopCode", DEPARTURE);
        ReflectionTestUtils.setField(route, "arrivalStopCodes", " 999, 999 ," + ARRIVAL);
        routeRepository.save(route);
    }

    @AfterEach
    void tearDown() {
        routeRepository.deleteAll();
        cityBusRepository.deleteAll();
    }

    @Test
    @DisplayName("출발 정류장 다음에 도착 정류장에 서는 버스만 연결한다")
    void linkOnlyBusesGoingToArrivalStop() {
        updater.update(Campus.CHEONAN, List.of(
                bus("가는버스", DEPARTURE, "150", ARRIVAL),
                bus("반대방향", ARRIVAL, "150", DEPARTURE),
                bus("안가는버스", DEPARTURE, "150")));

        assertThat(linkedBusNumbers()).containsExactly("가는버스");
    }

    @Test
    @DisplayName("노선이 바뀌면 다시 연결하고 바뀐 버스를 알려 준다")
    void applyChangedRoutes() {
        updater.update(Campus.CHEONAN, buses("1", "2", "3"));

        CityBusRouteUpdatedEvent result = updater.update(Campus.CHEONAN, buses("2", "3", "4"));

        assertThat(linkedBusNumbers()).containsExactlyInAnyOrder("2", "3", "4");
        assertThat(result.changes()).containsExactly("공주대 → 두정역: 추가 4 삭제 1");
        assertThat(result.problems()).isEmpty();
    }

    @Test
    @DisplayName("바뀐 것이 없으면 알리지 않고, 사라졌던 노선이 돌아와도 중복으로 저장하지 않는다")
    void doNotDuplicateBuses() {
        updater.update(Campus.CHEONAN, buses("1", "2", "3"));
        updater.update(Campus.CHEONAN, buses("2", "3"));
        updater.update(Campus.CHEONAN, buses("1", "2", "3"));

        CityBusRouteUpdatedEvent result = updater.update(Campus.CHEONAN, buses("1", "2", "3"));

        assertThat(result.changes()).isEmpty();
        assertThat(cityBusRepository.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("버스가 크게 줄어도 반영하고 알리지만, 하나도 없으면 기존 연결을 둔다")
    void applyDecreaseUnlessEmpty() {
        updater.update(Campus.CHEONAN, buses("1", "2", "3"));

        CityBusRouteUpdatedEvent result = updater.update(Campus.CHEONAN, buses("1"));

        assertThat(linkedBusNumbers()).containsExactly("1");
        assertThat(result.changes()).containsExactly("공주대 → 두정역: 삭제 2, 3");

        assertThat(updater.update(Campus.CHEONAN, List.of()).problems()).hasSize(1);
        assertThat(linkedBusNumbers()).containsExactly("1");
    }

    @Test
    @DisplayName("응답에 있는 버스는 도착 시간을 바꾸고 없는 버스는 비운다")
    void updateArrivalTimes() {
        updater.update(Campus.CHEONAN, buses("1", "2"));
        LocalDateTime now = LocalDateTime.now();
        cityBusService.updateArrivalTimes("CAB" + DEPARTURE,
                List.of(new TagoArrival("route-1", 60), new TagoArrival("route-2", 60)), now);

        cityBusService.updateArrivalTimes("CAB" + DEPARTURE,
                List.of(new TagoArrival("route-1", 120), new TagoArrival("route-1", 600)), now);

        assertThat(arrivalCount("route-1")).isEqualTo(2);
        assertThat(arrivalCount("route-2")).isZero();
    }

    @Test
    @DisplayName("5분 넘게 갱신되지 않은 도착 정보는 보여 주지 않는다")
    void hideStaleArrivalTimes() {
        updater.update(Campus.CHEONAN, buses("1"));

        cityBusService.updateArrivalTimes("CAB" + DEPARTURE,
                List.of(new TagoArrival("route-1", 900)), LocalDateTime.now().minusMinutes(6));

        assertThat(arrivalCount("route-1")).isZero();
    }

    @Test
    @DisplayName("시간표 경로에는 출발 정류장이 기점인 버스만 연결하고 실시간 수집에서 뺀다")
    void linkOnlyBusesStartingAtDepartureStop() {
        useTimetable();

        updater.update(Campus.CHEONAN, List.of(
                bus("기점버스", DEPARTURE, ARRIVAL),
                bus("지나가는버스", "050", DEPARTURE, ARRIVAL)));

        assertThat(cityBusRepository.findTimetableTargets()).extracting(CityBus::getBusNumber)
                .containsExactly("기점버스");
        assertThat(cityBusRepository.findCollectTargets()).isEmpty();
    }

    @Test
    @DisplayName("시간표가 바뀌면 반영하고, 그대로면 알리지 않는다")
    void updateTimetable() {
        List<PassingBus> buses = timetableBuses();
        givenTimes("06:00", "12:00", "22:05");

        assertThat(timetableUpdater.update(buses, TUESDAY).changes()).hasSize(1);
        assertThat(timetable()).containsExactly("06:00", "12:00", "22:05");
        assertThat(timetableUpdater.update(buses, TUESDAY).changes()).isEmpty();
    }

    @Test
    @DisplayName("비었거나, 첫차·막차가 다르거나, 읽지 못하면 기존 시간표를 유지한다")
    void keepTimetableWhenSuspicious() {
        List<PassingBus> buses = timetableBuses();
        givenTimes("06:00", "09:00", "12:00", "18:00", "22:00");
        timetableUpdater.update(buses, TUESDAY);

        givenTimes();
        assertThat(timetableUpdater.update(buses, TUESDAY).problems()).hasSize(1);
        givenTimes("07:00", "09:00", "12:00", "22:00");
        assertThat(timetableUpdater.update(buses, TUESDAY).problems()).hasSize(1);
        given(timetableClient.fetchTimetable(any())).willThrow(new BusTimetableException("실패"));
        assertThat(timetableUpdater.update(buses, TUESDAY).problems()).hasSize(1);

        assertThat(timetable()).hasSize(5);
    }

    @Test
    @DisplayName("운행 횟수가 크게 줄면 첫차와 막차를 확인할 수 있을 때만 반영한다")
    void applyTimetableDecreaseWhenVerified() {
        List<PassingBus> buses = timetableBuses();
        givenTimes("06:00", "09:00", "12:00", "18:00", "22:00");
        timetableUpdater.update(buses, TUESDAY);
        givenTimes("06:00", "22:00");

        TagoRoute unknownTimes = new TagoRoute("route-1", "1", "기점", "종점", null, null);
        assertThat(timetableUpdater.update(List.of(new PassingBus(TagoCity.CHEONAN, unknownTimes, List.of())), TUESDAY)
                .problems()).hasSize(1);
        assertThat(timetable()).hasSize(5);

        assertThat(timetableUpdater.update(buses, TUESDAY).changes()).hasSize(1);
        assertThat(timetable()).containsExactly("06:00", "22:00");
    }

    @Test
    @DisplayName("자정이 넘은 출발은 막차로 보고 첫차와 막차를 비교한다")
    void validateOverMidnight() {
        timetableBuses();
        givenTimes("00:05", "06:00", "12:00");
        TagoRoute lateRoute = new TagoRoute("route-1", "1", "기점", "종점", LocalTime.of(6, 0), LocalTime.of(23, 58));

        assertThat(timetableUpdater.update(List.of(new PassingBus(TagoCity.CHEONAN, lateRoute, List.of())), TUESDAY)
                .changes()).singleElement().asString().contains("첫차 06:00, 막차 00:05");
    }

    @Test
    @DisplayName("번호가 같은 다른 노선으로 바뀌거나 번호만 바뀌어도 알려 준다")
    void reportRouteReplacement() {
        updater.update(Campus.CHEONAN, buses("1", "2"));
        PassingBus replaced = withRoute(bus("2", DEPARTURE, ARRIVAL), "route-new", "2");
        PassingBus renumbered = withRoute(bus("1", DEPARTURE, ARRIVAL), "route-1", "9");

        assertThat(updater.update(Campus.CHEONAN, List.of(renumbered, replaced)).changes())
                .containsExactly("공주대 → 두정역: 추가 9 삭제 1 변경 2");
    }

    private PassingBus withRoute(PassingBus bus, String routeId, String number) {
        return new PassingBus(bus.city(), new TagoRoute(routeId, number, "기점", "종점",
                LocalTime.of(6, 0), LocalTime.of(22, 0)), bus.stops());
    }

    @Test
    @DisplayName("TAGO 버스가 없는 경로가 남아 있는지 알 수 있다")
    void findRouteWithoutTagoBus() {
        assertThat(routeRepository.existsRouteWithoutTagoBus()).isTrue();
        updater.update(Campus.CHEONAN, buses("1"));
        assertThat(routeRepository.existsRouteWithoutTagoBus()).isFalse();
    }

    @Test
    @DisplayName("ID가 없는 정류장은 무시한다")
    void ignoreStopWithoutId() {
        PassingBus bus = bus("1", DEPARTURE, ARRIVAL);
        List<TagoRouteStop> stops = new ArrayList<>(bus.stops());
        stops.add(new TagoRouteStop("", "이름만 있는 정류장", 3));

        updater.update(Campus.CHEONAN, List.of(new PassingBus(bus.city(), bus.route(), stops)));

        assertThat(linkedBusNumbers()).containsExactly("1");
    }

    @Test
    @DisplayName("평일과 시간이 다른 날이 있으면 알려 준다")
    void reportDifferentDays() {
        List<PassingBus> buses = timetableBuses();
        List<LocalTime> weekday = List.of(LocalTime.of(6, 0), LocalTime.of(22, 0));
        given(timetableClient.fetchTimetable(any())).willReturn(new BusTimetable(weekday,
                Map.of("주말", weekday, "방학 평일", List.of(LocalTime.of(6, 0)))));

        assertThat(timetableUpdater.update(buses, TUESDAY).problems()).singleElement().asString()
                .contains("방학 평일 시간이 평일과 달라요").doesNotContain("주말");

        assertThat(timetableUpdater.update(buses, TUESDAY).problems()).isEmpty();
        assertThat(timetableUpdater.update(buses, TUESDAY.minusDays(1)).problems()).hasSize(1);
    }

    @Test
    @DisplayName("도착 정보를 수집해도 같은 정류장의 시간표는 그대로 둔다")
    void keepTimetableWhenCollecting() {
        List<PassingBus> buses = timetableBuses();
        givenTimes("06:00", "22:00");
        timetableUpdater.update(buses, TUESDAY);

        cityBusService.updateArrivalTimes("CAB" + DEPARTURE, List.of(new TagoArrival("route-1", 60)), LocalDateTime.now());

        assertThat(timetable()).containsExactly("06:00", "22:00");
    }

    @Test
    @DisplayName("경로를 시간표 방식으로 바꾸면 이미 저장된 버스도 바뀌고 이전 시간은 비운다")
    void changeExistingBusToTimetable() {
        updater.update(Campus.CHEONAN, buses("1"));
        cityBusService.updateArrivalTimes("CAB" + DEPARTURE, List.of(new TagoArrival("route-1", 60)), LocalDateTime.now());

        timetableBuses();

        assertThat(cityBusRepository.findCollectTargets()).isEmpty();
        assertThat(cityBusRepository.findTimetableTargets()).singleElement()
                .satisfies(bus -> assertThat(bus.getArrivalTimes()).isEmpty());
    }

    @Test
    @DisplayName("시간표 경로와 실시간 경로가 같은 기점 버스를 쓰면 시간표를 유지한다")
    void keepTimetableWhenSharedWithRealtimeRoute() {
        Route realtimeRoute = Route.builder()
                .routeType(RouteType.OUTGOING).departureStop("공주대공과대학").arrivalStop("천안역")
                .origin("공주대").destination("천안역").campus(Campus.CHEONAN).build();
        ReflectionTestUtils.setField(realtimeRoute, "id", "route_2");
        ReflectionTestUtils.setField(realtimeRoute, "departureStopCode", DEPARTURE);
        ReflectionTestUtils.setField(realtimeRoute, "arrivalStopCodes", ARRIVAL);
        routeRepository.save(realtimeRoute);
        List<PassingBus> buses = timetableBuses();
        givenTimes("06:00", "22:00");
        timetableUpdater.update(buses, TUESDAY);

        updater.update(Campus.CHEONAN, buses);

        assertThat(timetable()).containsExactly("06:00", "22:00");
    }

    private void useTimetable() {
        Route route = routeRepository.findById("route_1").orElseThrow();
        ReflectionTestUtils.setField(route, "isTimetable", true);
        ReflectionTestUtils.setField(route, "buses", null);
        routeRepository.save(route);
    }

    private List<PassingBus> timetableBuses() {
        useTimetable();
        List<PassingBus> buses = buses("1");
        updater.update(Campus.CHEONAN, buses);
        return buses;
    }

    private void givenTimes(String... times) {
        List<LocalTime> departureTimes = Arrays.stream(times)
                .map(LocalTime::parse)
                .toList();
        given(timetableClient.fetchTimetable(any())).willReturn(new BusTimetable(departureTimes, Map.of("주말", departureTimes)));
    }

    private List<String> timetable() {
        return cityBusRepository.findTimetableTargets()
                .stream()
                .flatMap(bus -> bus.getArrivalTimes().stream())
                .sorted()
                .map(LocalTime::toString)
                .toList();
    }

    private int arrivalCount(String routeId) {
        return cityBusRepository.findByTagoStopId("CAB" + DEPARTURE)
                .stream()
                .filter(bus -> bus.getTagoRouteId().equals(routeId))
                .mapToInt(bus -> bus.getAvailableArrivalTimes().size())
                .sum();
    }

    private List<String> linkedBusNumbers() {
        return cityBusRepository.findCollectTargets()
                .stream()
                .map(CityBus::getBusNumber)
                .toList();
    }

    private List<PassingBus> buses(String... numbers) {
        return Arrays.stream(numbers)
                .map(number -> bus(number, DEPARTURE, ARRIVAL))
                .toList();
    }

    private PassingBus bus(String number, String... stopCodes) {
        List<TagoRouteStop> stops = IntStream.range(0, stopCodes.length)
                .mapToObj(index -> new TagoRouteStop("CAB" + stopCodes[index], "정류장", index + 1))
                .toList();
        return new PassingBus(TagoCity.CHEONAN, new TagoRoute("route-" + number, number, "기점", "종점",
                LocalTime.of(6, 0), LocalTime.of(22, 0)), stops);
    }
}
