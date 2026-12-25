package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.menu.CafeteriaMealListResponse;
import com.woopaca.likeknu.controller.dto.menu.MealListResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.service.MenuService;
import com.woopaca.likeknu.service.ScheduleService;
import com.woopaca.likeknu.service.chat.ChatSource.Type;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * AI가 부르는 조회 도구. 모두 읽기 전용이다.
 * 요청 스레드 밖에서 실행되므로 지연 로딩이 동작하도록 도구마다 트랜잭션을 연다.
 */
@Slf4j
@Component
public class ChatTools {

    private static final int MEAL_DAYS = 7;
    private static final int MAX_UPCOMING_SCHEDULES = 10;
    private static final int MAX_PAST_SCHEDULES = 5;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final CafeteriaRepository cafeteriaRepository;
    private final ShuttleRepository shuttleRepository;
    private final MenuService menuService;
    private final ScheduleService scheduleService;
    private final TransactionTemplate transaction;

    public ChatTools(CafeteriaRepository cafeteriaRepository, ShuttleRepository shuttleRepository,
                     MenuService menuService, ScheduleService scheduleService,
                     PlatformTransactionManager transactionManager) {
        this.cafeteriaRepository = cafeteriaRepository;
        this.shuttleRepository = shuttleRepository;
        this.menuService = menuService;
        this.scheduleService = scheduleService;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setReadOnly(true);
    }

    @Tool(name = "get_meals", description = """
            교내 식당의 식단과 운영 시간을 조회한다. 오늘부터 7일 안의 식단만 있다. \
            여러 날을 물으면 date에 첫날, days에 일수를 넣어 한 번에 조회한다.""")
    public Object getMeals(
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            @ToolParam(required = false, description = "조회할 첫날(yyyy-MM-dd). 비우면 오늘") String date,
            @ToolParam(required = false, description = "조회할 일수(1~7). 비우면 1") Integer days,
            ToolContext context
    ) {
        return query(context, "식단을 찾고 있어요", session -> {
            LocalDate today = LocalDate.now();
            LocalDate start = StringUtils.hasText(date) ? LocalDate.parse(date.strip()) : today;
            LocalDate end = start.plusDays(days == null ? 0 : Math.max(1, Math.min(days, MEAL_DAYS)) - 1L);
            if (end.isBefore(today) || start.isAfter(today.plusDays(MEAL_DAYS - 1))) {
                return new Notice("앱에는 오늘(" + today + ")부터 7일 안의 식단만 있다.");
            }

            List<Campus> campuses = resolveCampuses(campus, session);
            List<CafeteriaMeals> cafeterias = campuses.stream()
                    .flatMap(target -> cafeteriaRepository.findByCampus(target).stream())
                    .sorted(Comparator.comparing(Cafeteria::getCampus)
                            .thenComparing(Cafeteria::getSequence, Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(cafeteria -> toCafeteriaMeals(cafeteria, start, end))
                    .toList();
            campuses.forEach(target -> session.onSource()
                    .accept(new ChatSource(Type.MEAL, target.getName() + " 식단", target)));
            return cafeterias;
        });
    }

    @Tool(name = "get_shuttles", description = """
            학교 셔틀버스의 노선, 운행 요일, 전체 시간표와 다음 출발 시각을 조회한다. 시내버스 정보는 없다.""")
    public Object getShuttles(
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            ToolContext context
    ) {
        return query(context, "셔틀버스 시간을 찾고 있어요", session -> {
            List<Campus> campuses = resolveCampuses(campus, session);
            Set<Shuttle> shuttles = new LinkedHashSet<>();
            campuses.forEach(target -> shuttles.addAll(shuttleRepository.findByCampusesContains(target)));
            campuses.forEach(target -> session.onSource()
                    .accept(new ChatSource(Type.SHUTTLE, target.getName() + " 셔틀버스", target)));
            return new Shuttles(
                    "공휴일과 방학 운행 여부는 앱에 없다. 답변에 공휴일과 방학에는 다를 수 있다고 안내한다.",
                    shuttles.stream()
                            .sorted(Comparator.comparing(Shuttle::getSequence))
                            .map(this::toRoute)
                            .toList());
        });
    }

    @Tool(name = "search_schedules", description = """
            학사일정을 조회한다. 특정 일정을 물으면 keyword, 어느 달의 일정을 물으면 yearMonth를 넣는다. \
            keyword는 수강신청, 개강, 기말고사처럼 짧은 핵심 단어 하나로 넣는다.""")
    public Object searchSchedules(
            @ToolParam(required = false, description = "일정 이름의 핵심 단어") String keyword,
            @ToolParam(required = false, description = "조회할 달(yyyy-MM). keyword가 없을 때만 쓴다") String yearMonth,
            ToolContext context
    ) {
        return query(context, "학사일정을 찾고 있어요", session -> {
            Object result = StringUtils.hasText(keyword)
                    ? searchByKeyword(keyword.strip())
                    : toSchedules(scheduleService.getMonthlySchedules(StringUtils.hasText(yearMonth)
                    ? YearMonth.parse(yearMonth.strip()) : YearMonth.now()).schedules());
            session.onSource().accept(new ChatSource(Type.SCHEDULE, "학사일정", null));
            return result;
        });
    }

    /** 내부 오류 내용이 AI를 거쳐 답변에 나오지 않도록 정해진 문구만 돌려준다. */
    private Object query(ToolContext context, String status, Query query) {
        ChatToolSession session = ChatToolSession.from(context);
        session.onStatus().accept(status);
        try {
            return transaction.execute(ignored -> query.run(session));
        } catch (DateTimeException exception) {
            return new Notice("날짜 형식이 잘못됐다. 설명에 적힌 형식으로 다시 조회한다.");
        } catch (RuntimeException exception) {
            log.warn("[ChatTools] 조회 실패. status: {}", status, exception);
            return new Notice("지금은 이 정보를 조회할 수 없다. 앱의 해당 화면을 확인하라고 안내한다.");
        }
    }

    private List<Campus> resolveCampuses(Campus requested, ChatToolSession session) {
        Campus campus = requested == null ? session.campus() : requested;
        if (campus == Campus.ALL) {
            return Arrays.stream(Campus.values())
                    .filter(value -> value != Campus.ALL)
                    .toList();
        }
        return List.of(campus);
    }

    private CafeteriaMeals toCafeteriaMeals(Cafeteria cafeteria, LocalDate start, LocalDate end) {
        List<DayMeals> days = menuService.getCafeteriaMealsV2(cafeteria.getId())
                .stream()
                .filter(day -> !day.date().isBefore(start) && !day.date().isAfter(end))
                .map(this::toDayMeals)
                .toList();
        return new CafeteriaMeals(cafeteria.getCampus().getName(), cafeteria.getCafeteriaName(), days);
    }

    private DayMeals toDayMeals(CafeteriaMealListResponse day) {
        List<MealItem> meals = day.meals()
                .stream()
                .map(this::toMealItem)
                .toList();
        return new DayMeals(formatDate(day.date()), meals.isEmpty() ? "운영하지 않음" : null, meals);
    }

    private MealItem toMealItem(MealListResponse meal) {
        String menu = StringUtils.hasText(meal.menus()) ? meal.menus() : "등록된 메뉴 없음";
        return new MealItem(meal.mealType(), meal.operatingTime(), menu);
    }

    private ShuttleRoute toRoute(Shuttle shuttle) {
        List<String> buses = shuttle.getShuttleBuses()
                .stream()
                .sorted(Comparator.comparing(ShuttleBus::getDepartureTime))
                .map(this::toTimetable)
                .toList();
        return new ShuttleRoute(shuttle.getOrigin() + " → " + shuttle.getDestination(),
                formatDays(shuttle.getOperatingDays()), findNextDeparture(shuttle), shuttle.getNote(), buses);
    }

    private String findNextDeparture(Shuttle shuttle) {
        if (shuttle.getShuttleBuses().isEmpty() || shuttle.getOperatingDays().isEmpty()) {
            return null;
        }
        var next = shuttle.getNextDepartureDateTime();
        return formatDate(next.toLocalDate()) + " " + next.format(TIME_FORMAT);
    }

    private String toTimetable(ShuttleBus bus) {
        List<String> stops = bus.getShuttleTimes()
                .stream()
                .sorted(Comparator.comparing(ShuttleTime::getArrivalTime, Comparator.<LocalTime>naturalOrder())
                        .thenComparing(ShuttleTime::getSequence))
                .map(time -> time.getArrivalTime().format(TIME_FORMAT) + " " + time.getArrivalStop())
                .toList();
        return bus.getBusName() + ": " + String.join(" → ", stops);
    }

    /** "수강신청 기간"처럼 일정 이름과 띄어쓰기나 표현이 다르면 단어로 나눠 다시 찾는다. */
    private Object searchByKeyword(String keyword) {
        LocalDate today = LocalDate.now();
        ScheduleSearchResponse found = scheduleService.searchSchedules(keyword, today);
        if (!isEmpty(found)) {
            return toScheduleSearch(null, found.upcoming(), found.past());
        }

        List<ScheduleSearchResponse> partial = Arrays.stream(keyword.split("\\s+"))
                .filter(word -> word.length() > 1)
                .distinct()
                .map(word -> scheduleService.searchSchedules(word, today))
                .filter(result -> !isEmpty(result))
                .toList();
        if (partial.isEmpty()) {
            return new Notice("앱의 학사일정에 이 단어가 들어간 일정이 없다. 다른 단어나 달로 찾아볼 수 있다.");
        }
        return toScheduleSearch("검색어 전체와 맞는 일정은 없어 일부 단어만 맞는 일정을 찾았다. 물어본 일정이 맞는지 이름을 확인한다.",
                rankByMatch(partial, ScheduleSearchResponse::upcoming),
                rankByMatch(partial, ScheduleSearchResponse::past));
    }

    /** 많은 단어와 맞는 일정을 앞에 둔다. "1학기"처럼 흔한 단어가 핵심 단어를 가리지 않게 드문 단어일수록 높게 친다. */
    private List<ScheduleDto> rankByMatch(List<ScheduleSearchResponse> results,
                                          Function<ScheduleSearchResponse, List<ScheduleDto>> schedules) {
        Map<ScheduleDto, Double> scores = new LinkedHashMap<>();
        results.forEach(result -> {
            double score = 1.0 / (result.upcoming().size() + result.past().size());
            schedules.apply(result).forEach(schedule -> scores.merge(schedule, score, Double::sum));
        });
        return scores.entrySet()
                .stream()
                .sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
                .map(Map.Entry::getKey)
                .toList();
    }

    private ScheduleSearch toScheduleSearch(String notice, List<ScheduleDto> upcoming, List<ScheduleDto> past) {
        return new ScheduleSearch(notice,
                toSchedules(upcoming.stream().limit(MAX_UPCOMING_SCHEDULES).toList()),
                toSchedules(past.stream().limit(MAX_PAST_SCHEDULES).toList()));
    }

    private boolean isEmpty(ScheduleSearchResponse response) {
        return response.upcoming().isEmpty() && response.past().isEmpty();
    }

    private List<ScheduleItem> toSchedules(List<ScheduleDto> schedules) {
        return schedules.stream()
                .map(schedule -> new ScheduleItem(schedule.contents(),
                        formatDate(schedule.startDate()), formatDate(schedule.endDate())))
                .toList();
    }

    private String formatDays(Set<DayOfWeek> days) {
        return String.join(", ", days.stream()
                .sorted()
                .map(day -> day.getDisplayName(TextStyle.SHORT, Locale.KOREAN))
                .toList());
    }

    /** AI가 요일을 직접 계산하다 틀리지 않도록 날짜에 요일을 붙인다. */
    static String formatDate(LocalDate date) {
        return date + "(" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    private interface Query {

        Object run(ChatToolSession session);
    }

    record Notice(String notice) {
    }

    record CafeteriaMeals(String campus, String cafeteria, List<DayMeals> days) {
    }

    record DayMeals(String date, String notice, List<MealItem> meals) {
    }

    record MealItem(String meal, String hours, String menu) {
    }

    record Shuttles(String notice, List<ShuttleRoute> routes) {
    }

    record ShuttleRoute(String route, String days, String nextDeparture, String note, List<String> timetable) {
    }

    record ScheduleSearch(String notice, List<ScheduleItem> upcoming, List<ScheduleItem> past) {
    }

    record ScheduleItem(String name, String start, String end) {
    }
}
