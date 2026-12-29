package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.RouteType;
import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.Route;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.CityBusRepository;
import com.woopaca.likeknu.repository.CityBusTimetableHistoryRepository;
import com.woopaca.likeknu.repository.RouteRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
class AdminCityBusTest {

    private static final String YESAN = "route_yesan";
    private static final String JOCHIWON = "route_jochiwon";
    private static final String YESAN_SNAPSHOT = "411\t16:05\n903\t08:35 18:20";
    private static final String LIST = "/admin/city-buses";

    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private RouteRepository routeRepository;
    @Autowired
    private CityBusRepository cityBusRepository;
    @Autowired
    private CityBusTimetableHistoryRepository historyRepository;
    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        saveRoute(YESAN, Campus.YESAN, "예산캠퍼스", "터미널", null,
                bus("903", null, false, "08:35", "18:20"), bus("411", null, false, "16:05"));
        saveRoute(JOCHIWON, Campus.SINGWAN, "조치원역", "공주대", "293001084",
                bus("500", 34020, false, "08:30", "09:00"), bus("550", 12, false, "07:00"));
        saveRoute("route_auto", Campus.CHEONAN, "천안터미널", "공주대", "285000687", bus("112", 34010, false, "07:00"));
        saveRoute("route_realtime", Campus.SINGWAN, "신관초", "중동", "286066012", bus("108", 34020, true, "07:00"));
        flush();
    }

    @Test
    @DisplayName("직접 고쳐야 하는 노선만 보여주고, 자동으로 갱신되는 버스는 세지 않는다")
    void showsManagedRoutes() throws Exception {
        mockMvc.perform(get(LIST)).andExpect(status().isOk())
                .andExpect(content().string(containsString("예산캠퍼스 → 터미널")))
                .andExpect(content().string(containsString("버스 2개, 하루 3회")))
                .andExpect(content().string(containsString("버스 1개, 하루 2회")))
                .andExpect(content().string(not(containsString("천안터미널"))))
                .andExpect(content().string(not(containsString("신관초"))))
                .andExpect(content().string(not(containsString("되돌리기"))));
        mockMvc.perform(get(LIST + "/route_auto")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("버스를 고치고 추가하고 삭제한 뒤, 되돌리면 처음 시간표로 돌아간다")
    void updatesAndUndoes() throws Exception {
        String[] rows = {"903", "08:35, 0900\n00:10", "110-1", "7:05"};
        submit(YESAN, "CHECK", YESAN_SNAPSHOT, rows).andExpect(status().isOk())
                .andExpect(content().string(containsString("110-1번 (새 버스)")))
                .andExpect(content().string(containsString("411번 (삭제)")))
                .andExpect(content().string(containsString("09:00 추가")))
                .andExpect(content().string(containsString("<del class=\"badge\">18:20</del>")));
        assertThat(timetable(YESAN)).containsExactly("411 [16:05]", "903 [08:35, 18:20]");

        submit(YESAN, "SAVE", YESAN_SNAPSHOT, rows).andExpect(redirectedUrl(LIST));
        flush();
        assertThat(timetable(YESAN)).containsExactly("110-1 [07:05]", "903 [00:10, 08:35, 09:00]");
        assertThat(cityBusRepository.findAll()).extracting(CityBus::getBusNumber).doesNotContain("411");
        mockMvc.perform(get(LIST)).andExpect(content().string(containsString("에 수정")));

        mockMvc.perform(get(LIST + "/" + YESAN + "/undo")).andExpect(status().isOk())
                .andExpect(content().string(containsString("411번 (새 버스)")));
        mockMvc.perform(post(LIST + "/" + YESAN + "/undo").with(csrf())
                        .param("snapshot", "110-1\t07:05\r\n903\t08:35 09:00 00:10"))
                .andExpect(redirectedUrl(LIST));
        flush();
        assertThat(timetable(YESAN)).containsExactly("411 [16:05]", "903 [08:35, 18:20]");
        assertThat(historyRepository.findAll()).isEmpty();
        mockMvc.perform(get(LIST + "/" + YESAN + "/undo")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("버스가 하나일 때 시간에 쉼표가 있어도 나누지 않고 읽는다")
    void readsSingleBusWithComma() throws Exception {
        submit(JOCHIWON, "SAVE", "500\t08:30 09:00", "500", "08:30,10:00").andExpect(redirectedUrl(LIST));
        flush();
        assertThat(timetable(JOCHIWON)).containsExactly("500 [08:30, 10:00]", "550 [07:00]");
    }

    @Test
    @DisplayName("자동으로 연결되는 노선은 버스를 추가하거나 삭제할 수 없다")
    void keepsBusesOfAutomaticRoute() throws Exception {
        submit(JOCHIWON, "SAVE", "500\t08:30 09:00", "500", "08:30", "502", "07:30").andExpect(status().isBadRequest());
        submit(JOCHIWON, "SAVE", "500\t08:30 09:00").andExpect(status().isBadRequest());
        assertThat(timetable(JOCHIWON)).containsExactly("500 [08:30, 09:00]", "550 [07:00]");
    }

    @Test
    @DisplayName("잘못 입력하면 이유와 함께 입력한 내용을 그대로 보여주고 저장하지 않는다")
    void showsInputErrors() throws Exception {
        submit(YESAN, "SAVE", YESAN_SNAPSHOT, "903", "25:00", "903", "08:00", "", "09:00", "<b>1", " ", "", "")
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("‘25:00’는 올바른 시간이 아니에요.")))
                .andExpect(content().string(containsString("같은 번호가 이미 있어요.")))
                .andExpect(content().string(containsString("버스 번호를 입력해 주세요.")))
                .andExpect(content().string(containsString("출발 시간을 하나 이상 입력해 주세요.")))
                .andExpect(content().string(containsString("&lt;b&gt;1")));
        assertThat(timetable(YESAN)).containsExactly("411 [16:05]", "903 [08:35, 18:20]");
        assertThat(historyRepository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("수정 화면을 연 뒤에 시간표가 바뀌었으면 저장하지 않는다")
    void rejectsStaleForm() throws Exception {
        mockMvc.perform(post(LIST + "/" + YESAN).with(csrf()).param("step", "SAVE").param("snapshot", "903\t08:35")
                        .param("numbers", "903").param("times", "10:00")
                        .header("Referer", "https://server.like-knu.com/admin/city-buses/" + YESAN))
                .andExpect(redirectedUrl(LIST + "/" + YESAN))
                .andExpect(flash().attributeExists("error"));
        assertThat(timetable(YESAN)).containsExactly("411 [16:05]", "903 [08:35, 18:20]");
    }

    @Test
    @DisplayName("운행 횟수가 절반 넘게 줄면 경고하고, 바뀐 내용이 없으면 저장 버튼을 숨긴다")
    void warnsLargeDecrease() throws Exception {
        submit(YESAN, "CHECK", YESAN_SNAPSHOT, "903", "08:35")
                .andExpect(content().string(containsString("절반 넘게 줄어요")));
        submit(YESAN, "CHECK", YESAN_SNAPSHOT, "903", "08:35 18:20", "411", "16:05")
                .andExpect(content().string(containsString("바뀐 내용이 없어요")))
                .andExpect(content().string(not(containsString("value=\"SAVE\""))));
    }

    @Test
    @DisplayName("새로 연결된 버스의 시간표가 비어 있거나 번호가 길어도 다른 버스의 시간을 고칠 수 있다")
    void savesWithEmptyAutomaticBus() throws Exception {
        String longNumber = "503(세종터미널·정부청사·반석역 경유)";
        addBus(JOCHIWON, bus(longNumber, 34020, false));
        String snapshot = "500\t08:30 09:00\n" + longNumber + "\t";
        submit(JOCHIWON, "SAVE", snapshot, "500", "10:00", longNumber, "").andExpect(redirectedUrl(LIST));
        flush();
        assertThat(timetable(JOCHIWON)).containsExactly("500 [10:00]", longNumber + " []", "550 [07:00]");

        submit(JOCHIWON, "SAVE", "500\t10:00\n" + longNumber + "\t", "500", "", longNumber, "")
                .andExpect(content().string(containsString("출발 시간을 하나 이상 입력해 주세요.")));
    }

    @Test
    @DisplayName("번호가 같은 버스가 둘이어도 지운 시간이 남지 않는다")
    void updatesDuplicatedNumbers() throws Exception {
        addBus(JOCHIWON, bus("500", 34020, false, "09:00", "22:00"));
        submit(JOCHIWON, "SAVE", "500\t08:30 09:00 22:00", "500", "08:30 09:00").andExpect(redirectedUrl(LIST));
        flush();
        assertThat(cityBusRepository.findByRoutesContaining(routeRepository.findById(JOCHIWON).orElseThrow()).stream()
                .filter(bus -> bus.getBusNumber().equals("500"))
                .flatMap(bus -> bus.getArrivalTimes().stream()))
                .containsExactlyInAnyOrder(LocalTime.of(8, 30), LocalTime.of(9, 0));
    }

    @Test
    @DisplayName("자동으로 연결되는 노선을 되돌리면 지금 있는 버스의 시간만 되돌리고, 확인 화면도 그렇게 보여준다")
    void undoesOnlyLinkedBuses() throws Exception {
        addBus(JOCHIWON, bus("502", 34020, false, "07:30"));
        submit(JOCHIWON, "SAVE", "500\t08:30 09:00\n502\t07:30", "500", "10:00", "502", "07:30")
                .andExpect(redirectedUrl(LIST));
        flush();
        Route route = routeRepository.findById(JOCHIWON).orElseThrow();
        List<CityBus> buses = new ArrayList<>(route.getBuses());
        buses.removeIf(bus -> bus.getBusNumber().equals("502"));
        buses.add(cityBusRepository.save(bus("503", 34020, false, "06:00")));
        route.updateBuses(buses);
        flush();

        mockMvc.perform(get(LIST + "/" + JOCHIWON + "/undo")).andExpect(status().isOk())
                .andExpect(content().string(containsString("500번")))
                .andExpect(content().string(not(containsString("502번"))))
                .andExpect(content().string(not(containsString("503번"))));
        mockMvc.perform(post(LIST + "/" + JOCHIWON + "/undo").with(csrf()).param("snapshot", "500\t10:00\n503\t06:00"))
                .andExpect(redirectedUrl(LIST));
        flush();
        assertThat(timetable(JOCHIWON)).containsExactly("500 [08:30, 09:00]", "503 [06:00]", "550 [07:00]");
    }

    private void addBus(String routeId, CityBus bus) {
        Route route = routeRepository.findById(routeId).orElseThrow();
        List<CityBus> buses = new ArrayList<>(route.getBuses());
        buses.add(cityBusRepository.save(bus));
        route.updateBuses(buses);
        flush();
    }

    private ResultActions submit(String routeId, String step, String snapshot, String... rows) throws Exception {
        var request = post(LIST + "/" + routeId).with(csrf()).param("step", step).param("snapshot", snapshot);
        for (int i = 0; i < rows.length; i += 2) {
            request.param("numbers", rows[i]).param("times", rows[i + 1]);
        }
        return mockMvc.perform(request);
    }

    private List<String> timetable(String routeId) {
        return cityBusRepository.findByRoutesContaining(routeRepository.findById(routeId).orElseThrow()).stream()
                .map(bus -> bus.getBusNumber() + " " + new TreeSet<>((Collection<LocalTime>) bus.getArrivalTimes()))
                .sorted()
                .toList();
    }

    private void saveRoute(String id, Campus campus, String origin, String destination, String stopCode, CityBus... buses) {
        Route route = Route.builder().routeType(RouteType.OUTGOING).departureStop(origin).arrivalStop(destination)
                .origin(origin).destination(destination).campus(campus).build();
        ReflectionTestUtils.setField(route, "id", id);
        ReflectionTestUtils.setField(route, "departureStopCode", stopCode);
        route.updateBuses(cityBusRepository.saveAll(Arrays.asList(buses)));
        routeRepository.save(route);
    }

    private static CityBus bus(String number, Integer cityCode, boolean isRealtime, String... times) {
        CityBus bus = CityBus.builder().busNumber(number).busName(number).busColor("95C53C").busStop("정류장")
                .isRealtime(isRealtime)
                .arrivalTimes(new ArrayList<>(Arrays.stream(times).map(LocalTime::parse).toList())).build();
        ReflectionTestUtils.setField(bus, "tagoCityCode", cityCode);
        return bus;
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }
}
