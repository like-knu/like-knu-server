package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.service.MenuService;
import com.woopaca.likeknu.service.ScheduleService;
import com.woopaca.likeknu.service.chat.ChatSource.Type;
import com.woopaca.likeknu.service.chat.ChatTools.CafeteriaMeals;
import com.woopaca.likeknu.service.chat.ChatTools.Notice;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleItem;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleSearch;
import com.woopaca.likeknu.service.chat.ChatTools.Shuttles;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import({ChatTools.class, MenuService.class, ScheduleService.class})
class ChatToolsTest {

    /** MySQL 전용 SET 컬럼 때문에 H2에는 셔틀 테이블이 없다. */
    @MockitoBean
    private ShuttleRepository shuttleRepository;
    @Autowired
    private ChatTools chatTools;
    @Autowired
    private TestEntityManager entityManager;

    private final LocalDate today = LocalDate.now();
    private final List<ChatSource> sources = new ArrayList<>();
    private final ToolContext context = new ToolContext(
            new ChatToolSession(Campus.CHEONAN, ignored -> { }, sources::add).toContext());

    @BeforeEach
    void setUp() {
        saveCafeteria("학생식당", Campus.CHEONAN, "제육볶음");
        saveCafeteria("드림", Campus.SINGWAN, "비빔밥");
    }

    @DisplayName("캠퍼스를 말하지 않으면 학생이 설정한 캠퍼스의 오늘 식단을 조회한다")
    @Test
    void should_findMeals() {
        assertThat(meals(chatTools.getMeals(null, null, null, context))).singleElement().satisfies(cafeteria -> {
            assertThat(cafeteria.cafeteria()).isEqualTo("학생식당");
            assertThat(cafeteria.days()).singleElement().satisfies(day -> {
                assertThat(day.date()).startsWith(today.toString());
                assertThat(day.meals()).singleElement()
                        .satisfies(meal -> assertThat(meal.menu()).isEqualTo("제육볶음"));
            });
        });
        assertThat(sources).containsExactly(new ChatSource(Type.MEAL, "천안캠 식단", Campus.CHEONAN));

        assertThat(meals(chatTools.getMeals(Campus.ALL, null, null, context)))
                .extracting(CafeteriaMeals::cafeteria).containsExactly("드림", "학생식당");
        assertThat(meals(chatTools.getMeals(Campus.SINGWAN, today.plusDays(5).toString(), 7, context)))
                .singleElement().satisfies(cafeteria -> assertThat(cafeteria.days()).hasSize(2));
    }

    @DisplayName("식단이 없는 날짜와 잘못된 날짜는 이유를 알려 준다")
    @Test
    void should_explain_when_mealDateIsInvalid() {
        assertThat(chatTools.getMeals(null, today.plusDays(7).toString(), null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.getMeals(null, today.minusDays(1).toString(), null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.getMeals(null, "내일", null, context)).isInstanceOf(Notice.class);
        assertThat(sources).isEmpty();
    }

    @DisplayName("학사일정을 단어나 달로 찾는다")
    @Test
    void should_findSchedules() {
        entityManager.persist(AcademicCalendar.builder().contents("1학기 수강신청기간")
                .startDate(today.plusDays(1)).endDate(today.plusDays(2)).build());
        entityManager.persist(AcademicCalendar.builder().contents("2학기 수강신청기간")
                .startDate(today.minusDays(3)).endDate(today.minusDays(2)).build());

        assertThat(chatTools.searchSchedules("수강신청 기간", null, context))
                .isInstanceOfSatisfying(ScheduleSearch.class, found -> {
                    assertThat(found.upcoming()).extracting(ScheduleItem::name).containsExactly("1학기 수강신청기간");
                    assertThat(found.past()).extracting(ScheduleItem::name).containsExactly("2학기 수강신청기간");
                });
        assertThat(chatTools.searchSchedules("축제", null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.searchSchedules(null, today.plusDays(1).toString().substring(0, 7), context))
                .asInstanceOf(InstanceOfAssertFactories.list(ScheduleItem.class))
                .extracting(ScheduleItem::name).contains("1학기 수강신청기간");
    }

    @DisplayName("흔한 단어와 맞는 일정이 많아도 핵심 단어와 맞는 일정을 먼저 보내고, 일부만 맞았다고 알린다")
    @Test
    void should_findKeySchedule_when_keywordHasCommonWord() {
        for (int i = 1; i <= 12; i++) {
            entityManager.persist(AcademicCalendar.builder().contents("1학기 일정 " + i)
                    .startDate(today.plusDays(i)).endDate(today.plusDays(i)).build());
        }
        entityManager.persist(AcademicCalendar.builder().contents("기말고사")
                .startDate(today.plusDays(90)).endDate(today.plusDays(95)).build());

        assertThat(chatTools.searchSchedules("1학기 기말고사", null, context))
                .isInstanceOfSatisfying(ScheduleSearch.class, found -> {
                    assertThat(found.upcoming()).hasSize(10).first()
                            .extracting(ScheduleItem::name).isEqualTo("기말고사");
                    assertThat(found.notice()).contains("일부 단어");
                });
    }

    @DisplayName("셔틀버스 시간표를 정류장 순서로 정리하고 공휴일과 방학 안내를 함께 보낸다")
    @Test
    void should_findShuttles() {
        Shuttle shuttle = Shuttle.builder().origin("천안캠").destination("신관캠")
                .operatingDays(EnumSet.allOf(DayOfWeek.class)).build();
        shuttle.getShuttleBuses().add(ShuttleBus.builder().busName("1호차").shuttle(shuttle).shuttleTimes(List.of(
                new ShuttleTime(2, "신관캠", LocalTime.of(9, 0)),
                new ShuttleTime(1, "천안캠", LocalTime.of(8, 0)))).build());
        when(shuttleRepository.findByCampusesContains(Campus.CHEONAN)).thenReturn(List.of(shuttle));

        assertThat(chatTools.getShuttles(null, context)).isInstanceOfSatisfying(Shuttles.class, shuttles -> {
            assertThat(shuttles.notice()).contains("공휴일", "방학");
            assertThat(shuttles.routes()).singleElement().satisfies(route -> {
                assertThat(route.route()).isEqualTo("천안캠 → 신관캠");
                assertThat(route.nextDeparture()).endsWith("08:00");
                assertThat(route.timetable()).containsExactly("1호차: 08:00 천안캠 → 09:00 신관캠");
            });
        });
    }

    @DisplayName("조회에 실패하면 내부 오류 내용 없이 정해진 안내만 보낸다")
    @Test
    void should_hideInternalError() {
        when(shuttleRepository.findByCampusesContains(any())).thenThrow(new IllegalStateException("device-id secret"));

        assertThat(chatTools.getShuttles(null, context)).isInstanceOfSatisfying(Notice.class,
                notice -> assertThat(notice.notice()).doesNotContain("secret"));
        assertThat(sources).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private List<CafeteriaMeals> meals(Object result) {
        return (List<CafeteriaMeals>) result;
    }

    private void saveCafeteria(String name, Campus campus, String menu) {
        Cafeteria cafeteria = Cafeteria.builder().cafeteriaName(name).campus(campus).sequence(1)
                .weekdayLunch("11:30 ~ 13:30").weekendLunch("12:00 ~ 13:00").build();
        ReflectionTestUtils.setField(cafeteria, "id", name);
        entityManager.persist(cafeteria);
        entityManager.persist(Menu.builder().cafeteria(cafeteria).mealType(MealType.LUNCH)
                .menuDate(today).menus(menu).build());
    }
}
