package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.admin.AdminShuttleService.Change;
import com.woopaca.likeknu.admin.AdminShuttleService.PeriodForm;
import com.woopaca.likeknu.admin.AdminShuttleService.PeriodStatus;
import com.woopaca.likeknu.admin.AdminShuttleService.RouteForm;
import com.woopaca.likeknu.controller.dto.shuttlebus.ShuttleBusesArrivalTimeResponse;
import com.woopaca.likeknu.entity.ShuttlePeriod;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.ShuttleBusRepository;
import com.woopaca.likeknu.repository.ShuttlePeriodRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
class AdminShuttleTest {

    private static final List<DayOfWeek> WEEKDAYS = List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY);
    private static final LocalDate TODAY = LocalDate.now();

    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AdminShuttleService shuttleService;
    @Autowired
    private ShuttlePeriodRepository periodRepository;
    @Autowired
    private ShuttleBusRepository shuttleBusRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManager entityManager;

    /** 운행 요일 칸이 MySQL의 SET이라 테스트 DB에는 표가 자동으로 만들어지지 않는다. */
    @BeforeAll
    static void createTable(@Autowired JdbcTemplate jdbcTemplate) {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS shuttle (id VARCHAR(60) PRIMARY KEY, origin VARCHAR(20), "
                + "destination VARCHAR(20), shuttle_type VARCHAR(20), note VARCHAR(100), sequence INT, operating_days VARCHAR(100))");
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("INSERT INTO shuttle (id, origin, destination, shuttle_type, note, sequence, operating_days) "
                + "VALUES ('s1', '천안', '신관캠', 'SCHOOL_BUS', '안내', 1, 'MONDAY,TUESDAY')");
        jdbcTemplate.update("INSERT INTO shuttle_bus (id, bus_name, shuttle_id) VALUES ('late', '2호차', 's1'), ('early', '1호차', 's1')");
        jdbcTemplate.update("INSERT INTO shuttle_time (bus_id, arrival_stop, arrival_time, sequence) VALUES "
                + "('late', '학교', '10:00', 2), ('late', '역', '09:00', 1), ('early', '역', '07:40', 1), ('early', '학교', '08:45', 2)");
    }

    @Test
    @DisplayName("바꾼 버스의 시각만 순서에 맞는 정류장에 저장하고, 안내문과 요일도 바꾼다")
    void updatesRoute() {
        RouteForm saved = shuttleService.getRoute("s1").form();
        assertThat(saved.times()).containsExactly("07:40", "08:45", "09:00", "10:00");
        RouteForm form = new RouteForm(" ", List.of(DayOfWeek.MONDAY), List.of("07:40", "08:45", "09:05", "10:00"), saved.snapshot());

        assertThat(shuttleService.previewRoute("s1", form)).containsExactly(
                new Change("안내문", "안내", "없음"), new Change("운행 요일", "월, 화", "월"),
                new Change("09:00 출발 · 2호차 · 역", "09:00", "09:05"));
        shuttleService.updateRoute("s1", form);
        entityManager.flush();
        entityManager.clear();

        RouteForm updated = shuttleService.getRoute("s1").form();
        assertThat(updated.note()).isNull();
        assertThat(updated.days()).containsExactly(DayOfWeek.MONDAY);
        assertThat(updated.times()).isEqualTo(form.times());
        assertThat(jdbcTemplate.queryForList("SELECT arrival_stop FROM shuttle_time WHERE bus_id = 'late' ORDER BY sequence", String.class))
                .containsExactly("역", "학교");

        // 고치기 전에 연 화면에서는 저장할 수 없다.
        assertThatThrownBy(() -> shuttleService.updateRoute("s1", form)).hasMessageContaining("그사이");
    }

    @Test
    @DisplayName("두 정류장의 시각이 같아도 앱에는 들르는 순서로 보낸다")
    void keepsStopOrderWhenTimesAreSame() {
        jdbcTemplate.update("DELETE FROM shuttle_time WHERE bus_id = 'early'");
        jdbcTemplate.update("INSERT INTO shuttle_time (bus_id, arrival_stop, arrival_time, sequence) VALUES "
                + "('early', '가 도착', '08:45', 2), ('early', '나 정류장', '08:45', 1)");

        var bus = shuttleBusRepository.findById("early").orElseThrow();
        assertThat(ShuttleBusesArrivalTimeResponse.of(bus).times().toString()).containsSubsequence("나 정류장", "가 도착");
    }

    @Test
    @DisplayName("잘못된 노선 정보는 저장하지 않는다")
    void rejectsInvalidRoute() {
        RouteForm saved = shuttleService.getRoute("s1").form();
        assertRouteError(saved, "안내", WEEKDAYS, saved.times(), "바뀐 내용이 없어요");
        assertRouteError(saved, "가".repeat(101), WEEKDAYS, saved.times(), "100자 이하");
        assertRouteError(saved, "안내", null, saved.times(), "요일을 하나 이상");
        assertRouteError(saved, "안내", WEEKDAYS, List.of("07:40", "07:30", "09:00", "10:00"), "학교 시각이 앞 정류장보다 빨라요");
        assertRouteError(saved, "안내", WEEKDAYS, List.of("07:40", "", "09:00", "10:00"), "시각을 모두");
        assertRouteError(saved, "안내", WEEKDAYS, List.of("07:40"), "시각을 모두");
    }

    private void assertRouteError(RouteForm saved, String note, List<DayOfWeek> days, List<String> times, String message) {
        assertThatThrownBy(() -> shuttleService.updateRoute("s1", new RouteForm(note, days, times, saved.snapshot())))
                .isInstanceOf(BusinessException.class).hasMessageContaining(message);
    }

    @Test
    @DisplayName("운행 기간을 두 버스에 한 번에 추가하고, 시작일을 바꾸거나 시작 전인 기간을 지운다")
    void managesPeriods() {
        LocalDate start = TODAY.plusDays(10);
        shuttleService.createPeriods(new PeriodForm("1학기", List.of(ShuttleType.values()), start, start.plusDays(100), null));
        assertThat(shuttleService.findPeriods()).extracting(AdminShuttleService.PeriodView::typeName).containsExactly("순환버스", "등교버스");

        String snapshot = shuttleService.getPeriod(ShuttleType.SCHOOL_BUS, start).snapshot();
        shuttleService.updatePeriod(ShuttleType.SCHOOL_BUS, start, new PeriodForm("1학기", null, start, start.plusDays(90), snapshot));
        // 고치기 전에 연 화면에서는 저장할 수 없다.
        PeriodForm stale = new PeriodForm("봄학기", null, start, start.plusDays(100), snapshot);
        assertThatThrownBy(() -> shuttleService.updatePeriod(ShuttleType.SCHOOL_BUS, start, stale)).hasMessageContaining("그사이");

        shuttleService.updatePeriod(ShuttleType.SCHOOL_BUS, start, new PeriodForm("1학기", null, start.minusDays(1), start.plusDays(100),
                shuttleService.getPeriod(ShuttleType.SCHOOL_BUS, start).snapshot()));
        entityManager.flush();
        assertThat(periodRepository.count()).isEqualTo(2);
        assertThat(shuttleService.getPeriod(ShuttleType.SCHOOL_BUS, start.minusDays(1)).status()).isEqualTo(PeriodStatus.SCHEDULED);

        shuttleService.deletePeriod(ShuttleType.CIRCULAR_BUS, start);
        assertThat(periodRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("겹치거나 날짜가 뒤바뀐 기간은 저장하지 않고, 시작한 기간은 지우지 않는다")
    void rejectsInvalidPeriod() {
        periodRepository.save(new ShuttlePeriod(ShuttleType.SCHOOL_BUS, TODAY, TODAY.plusDays(10), "2학기"));
        List<ShuttleType> types = List.of(ShuttleType.values());

        assertPeriodError(new PeriodForm("1학기", types, TODAY.plusDays(10), TODAY.plusDays(20), null), "겹쳐요");
        assertPeriodError(new PeriodForm("1학기", types, TODAY.plusDays(20), TODAY.plusDays(19), null), "마지막 운행일");
        assertPeriodError(new PeriodForm("", types, TODAY.plusDays(20), TODAY.plusDays(30), null), "학기 이름");
        assertPeriodError(new PeriodForm("1학기", null, TODAY.plusDays(20), TODAY.plusDays(30), null), "적용할 버스");
        assertThatThrownBy(() -> shuttleService.deletePeriod(ShuttleType.SCHOOL_BUS, TODAY)).hasMessageContaining("이미 시작한");
        assertThat(periodRepository.count()).isEqualTo(1);
    }

    private void assertPeriodError(PeriodForm form, String message) {
        assertThatThrownBy(() -> shuttleService.createPeriods(form))
                .isInstanceOf(BusinessException.class).hasMessageContaining(message);
    }

    @Test
    @DisplayName("확인 화면에서는 저장하지 않고, 돌아가면 입력한 값이 남아 있고, 저장하면 목록으로 간다")
    void confirmsBeforeSave() throws Exception {
        String snapshot = shuttleService.getRoute("s1").form().snapshot();
        mockMvc.perform(get("/admin/shuttles")).andExpect(status().isOk())
                .andExpect(content().string(containsString("천안 → 신관캠"))).andExpect(content().string(containsString("07:40  09:00")));
        mockMvc.perform(get("/admin/shuttles/s1")).andExpect(status().isOk())
                .andExpect(content().string(containsString("value=\"07:40\"")));

        mockMvc.perform(routeRequest("CHECK", "07:45", snapshot)).andExpect(status().isOk())
                .andExpect(content().string(containsString("변경 내용 확인")))
                .andExpect(content().string(containsString("name=\"times\" value=\"07:45\"")));
        assertThat(shuttleService.getRoute("s1").form().times()).startsWith("07:40");
        mockMvc.perform(routeRequest("EDIT", "07:45", snapshot))
                .andExpect(content().string(containsString("data-saved=\"07:40\" value=\"07:45\"")));
        mockMvc.perform(routeRequest("CHECK", "08:50", snapshot))
                .andExpect(content().string(containsString("앞 정류장보다 빨라요")))
                .andExpect(content().string(containsString("value=\"08:50\"")));
        mockMvc.perform(routeRequest("SAVE", "07:45", snapshot)).andExpect(redirectedUrl("/admin/shuttles"));
        assertThat(shuttleService.getRoute("s1").form().times()).startsWith("07:45");
        mockMvc.perform(get("/admin/shuttles/none")).andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("노선을 찾을 수 없어요.")));
    }

    private static MockHttpServletRequestBuilder routeRequest(
            String step, String firstTime, String snapshot) {
        return post("/admin/shuttles/s1").with(csrf()).param("step", step).param("note", "안내")
                .param("days", "MONDAY", "TUESDAY").param("times", firstTime, "08:45", "09:00", "10:00").param("snapshot", snapshot);
    }

    @Test
    @DisplayName("운행 기간 화면에서 추가하고 고치고 지운다")
    void rendersPeriodPages() throws Exception {
        LocalDate start = TODAY.plusDays(10);
        String path = "/admin/shuttles/periods/SCHOOL_BUS/" + start;
        String[] dates = {start.toString(), start.plusDays(30).toString()};
        mockMvc.perform(get("/admin/shuttles/periods/new")).andExpect(status().isOk())
                .andExpect(content().string(containsString("운행 기간 추가")));
        for (String step : List.of("CHECK", "EDIT")) {
            mockMvc.perform(post("/admin/shuttles/periods/new").with(csrf()).param("step", step).param("name", "1학기")
                            .param("types", "SCHOOL_BUS").param("startDate", dates[0]).param("endDate", dates[1]))
                    .andExpect(status().isOk()).andExpect(content().string(containsString("value=\"" + dates[0] + "\"")));
        }
        assertThat(periodRepository.count()).isZero();
        mockMvc.perform(post("/admin/shuttles/periods/new").with(csrf()).param("step", "SAVE").param("name", "1학기")
                        .param("types", "SCHOOL_BUS").param("startDate", dates[0]).param("endDate", dates[1]))
                .andExpect(redirectedUrl("/admin/shuttles"));

        mockMvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().string(containsString("운행 기간 지우기")))
                .andExpect(content().string(not(containsString("적용할 버스"))));
        String snapshot = shuttleService.getPeriod(ShuttleType.SCHOOL_BUS, start).snapshot();
        mockMvc.perform(get(path)).andExpect(content().string(containsString("value=\"" + snapshot + "\"")));
        mockMvc.perform(post(path).with(csrf()).param("step", "CHECK").param("name", "여름학기").param("snapshot", snapshot)
                        .param("startDate", dates[0]).param("endDate", dates[1]))
                .andExpect(content().string(containsString("여름학기 · ")))
                .andExpect(content().string(containsString("name=\"snapshot\" value=\"" + snapshot + "\"")));
        mockMvc.perform(post(path + "/delete").with(csrf())).andExpect(redirectedUrl("/admin/shuttles"));
        assertThat(periodRepository.count()).isZero();
    }
}
