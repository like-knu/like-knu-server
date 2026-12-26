package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.controller.dto.menu.CafeteriaMealListResponse;
import com.woopaca.likeknu.controller.dto.menu.MealListResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.DepartmentRepository;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.service.MenuService;
import com.woopaca.likeknu.service.ScheduleService;
import com.woopaca.likeknu.service.chat.AnnouncementFinder.Found;
import com.woopaca.likeknu.service.chat.AnnouncementFinder.Scope;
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
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
    private static final String IF_NOT_FOUND = "물어본 내용이 이 본문에 없으면 아직 답하지 않는다. 검색 결과에서 같은 주제의 "
            + "다른 공지를 골라 read_announcement로 읽는다. 신청, 변경, 환불 안내에도 전체 일정이 적혀 있다.";
    /** 접수 기간이 긴 공모전도 대부분 들어오는 기간 */
    private static final int ONGOING_DAYS = 90;
    private static final int OLD_DAYS = 180;
    private static final Duration PERIOD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final Duration DELETED_TIME_LIMIT = Duration.ofSeconds(3);
    private static final List<String> PERIOD_UNKNOWN = List.of(AnnouncementPeriod.UNKNOWN);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final CafeteriaRepository cafeteriaRepository;
    private final ShuttleRepository shuttleRepository;
    private final MenuService menuService;
    private final ScheduleService scheduleService;
    private final AnnouncementFinder announcementFinder;
    private final AnnouncementContentReader contentReader;
    private final AnnouncementRepository announcementRepository;
    private final DepartmentRepository departmentRepository;
    private final TransactionTemplate transaction;

    public ChatTools(CafeteriaRepository cafeteriaRepository, ShuttleRepository shuttleRepository,
                     MenuService menuService, ScheduleService scheduleService,
                     AnnouncementFinder announcementFinder, AnnouncementContentReader contentReader,
                     AnnouncementRepository announcementRepository,
                     DepartmentRepository departmentRepository,
                     PlatformTransactionManager transactionManager) {
        this.cafeteriaRepository = cafeteriaRepository;
        this.shuttleRepository = shuttleRepository;
        this.menuService = menuService;
        this.scheduleService = scheduleService;
        this.announcementFinder = announcementFinder;
        this.contentReader = contentReader;
        this.announcementRepository = announcementRepository;
        this.departmentRepository = departmentRepository;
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
            campuses.forEach(target -> session.addSource(ChatSource.of(Type.MEAL, target.getName() + " 식단", target)));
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
            campuses.forEach(target -> session.addSource(ChatSource.of(Type.SHUTTLE, target.getName() + " 셔틀버스", target)));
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
            session.addSource(ChatSource.of(Type.SCHEDULE, "학사일정", null));
            return result;
        });
    }

    @Tool(name = "search_announcements", description = """
            학교 공지의 제목을 검색해 최신순으로 돌려준다. 장학금, 근로, 모집, 생활관 입실, 도서관, 채용, 학과 소식을 \
            물으면 쓴다. keyword는 '국가장학금 신청'처럼 핵심 단어 1~3개를 띄어 넣는다. \
            서로 다른 주제를 함께 물으면 '장학금, 근로'처럼 쉼표로 나눈다. \
            내용을 물으면 결과의 number로 read_announcement를 부른다. '지금 진행 중인', '신청할 수 있는', '마감 안 된'처럼 \
            현재 가능한 것을 물으면 ongoing을 true로 한다.""")
    public Object searchAnnouncements(
            @ToolParam(required = false, description = "제목에서 찾을 핵심 단어. 비우면 최신 공지") String keyword,
            @ToolParam(required = false, description = """
                    게시판. STUDENT_NEWS 학생소식, LIBRARY 도서관, DORMITORY 생활관(기숙사), RECRUITMENT 채용, \
                    DEPARTMENT 학생이 고른 학과. 비우면 전체""") Category category,
            @ToolParam(required = false, description = "학생이 특정 학과를 말했을 때만 넣는 학과의 정식 이름") String departmentName,
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            @ToolParam(required = false, description = """
                    true면 최근 공지만 찾고, 본문에 적힌 신청 기간을 함께 돌려준다. 비우면 false""") Boolean ongoing,
            ToolContext context
    ) {
        boolean isOngoing = Boolean.TRUE.equals(ongoing);
        LocalDate since = isOngoing ? LocalDate.now().minusDays(ONGOING_DAYS) : null;
        Query search = session -> {
            Campus target = campus == null ? session.campus() : campus;
            if (StringUtils.hasText(departmentName)) {
                List<Department> departments = announcementFinder.findDepartments(departmentName);
                if (departments.size() == 1) {
                    return searchDepartment(keyword, departments.get(0), since, session);
                }
                return departments.isEmpty()
                        ? new Notice("앱에 이 이름의 학과가 없다. 정확한 학과 이름을 물어본다.")
                        : new Notice("이름이 비슷한 학과가 여럿이다. 어느 학과인지 물어본다: " + String.join(", ",
                        departments.stream().map(Department::getName).toList()));
            }
            if (category != Category.DEPARTMENT) {
                return search(keyword, new Scope(target, category, session.departmentId(), false, since), session);
            }
            if (session.departmentId() == null) {
                session.addSource(ChatSource.of(Type.DEPARTMENT_SELECT, "학과 선택", null));
                return new Notice("학생이 앱에서 학과를 고르지 않았다. 학과를 고르거나 학과 이름을 알려 달라고 안내한다.");
            }
            return searchDepartment(keyword, departmentRepository.findById(session.departmentId()).orElseThrow(),
                    since, session);
        };
        return run(context, "공지를 찾고 있어요", session -> searchExisting(search, isOngoing, session));
    }

    @Tool(name = "read_announcement", description = """
            search_announcements에서 찾은 공지의 본문을 읽는다. 신청 기간, 대상, 금액, 방법처럼 제목만으로 알 수 없는 \
            내용을 물으면 쓴다.""")
    public Object readAnnouncement(
            @ToolParam(description = "search_announcements 결과의 number") int number,
            ToolContext context
    ) {
        // 원문을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션을 열지 않는다.
        return run(context, "공지 내용을 읽고 있어요", session -> {
            Announcement announcement = session.findAnnouncementId(number)
                    .flatMap(announcementRepository::findById)
                    .orElse(null);
            if (announcement == null) {
                return new Notice("이 번호의 공지가 없다. 먼저 search_announcements로 찾는다.");
            }
            Optional<AnnouncementContent> read = contentReader.read(announcement);
            if (read.filter(AnnouncementContent::isDeleted).isPresent()) {
                session.excludeDeleted(announcement.getId());
                return new Notice(describeDeleted(List.of(announcement)));
            }
            session.addSource(ChatSource.announcement(announcement));
            return read
                    .<Object>map(content -> toAnnouncementDetail(announcement, content))
                    .orElseGet(() -> new Notice("지금은 이 공지의 본문을 읽을 수 없다. 제목과 날짜만 알려 주고, "
                            + "내용은 답변 아래의 원문에서 확인하라고 안내한다."));
        });
    }

    private Object searchDepartment(String keyword, Department department, LocalDate since,
                                    ChatToolSession session) {
        if (!department.isCollecting() || department.getLastCollectedAt() == null) {
            session.addSource(ChatSource.departmentHomepage(department));
            return new Notice(department.getName() + " 공지는 앱에 아직 없다. 공지가 없다는 뜻이 아니다. "
                    + "답변 아래의 학과 홈페이지에서 확인하라고 안내한다.");
        }
        return search(keyword, new Scope(Campus.ALL, null, department.getId(), true, since), session);
    }

    private Object search(String keyword, Scope scope, ChatToolSession session) {
        Found found = announcementFinder.find(keyword, scope);
        session.suggestSources(found.announcements()
                .stream()
                .map(ChatSource::announcement)
                .toList(), scope.since() != null);
        // 물어본 공지가 지워졌는데 작년 공지만 나오면 올해는 없었던 것처럼 답하므로, 찾은 것보다 최신인 것도 알린다.
        List<Announcement> deleted = announcementFinder.findDeleted(keyword, scope)
                .stream()
                .filter(item -> found.isPartial() || found.announcements().stream().noneMatch(existing ->
                        !existing.getAnnouncementDate().isBefore(item.getAnnouncementDate())))
                .toList();
        if (found.announcements().isEmpty() && !deleted.isEmpty()) {
            return new Notice(describeDeleted(deleted));
        }
        if (found.announcements().isEmpty()) {
            return new Notice((scope.since() == null ? "" : "최근 " + ONGOING_DAYS + "일 안에 올라온 공지 중 ")
                    + "제목에 이 단어가 들어간 공지가 없다. 더 짧거나 비슷한 단어로 한 번 더 찾아볼 수 있다.");
        }
        return new AnnouncementSearch(describe(found),
                found.announcements()
                        .stream()
                        .map(announcement -> toAnnouncementItem(announcement, session))
                        .toList(),
                deleted.isEmpty() ? null : describeDeleted(deleted));
    }

    private String describeDeleted(List<Announcement> deleted) {
        return "물어본 말과 맞는 이 공지는 학교 홈페이지에서 삭제됐다: "
                + String.join(", ", deleted.stream().map(Announcement::getAnnouncementTitle).distinct().toList())
                + ". 이 공지를 물었다면 다시 찾지 말고, 삭제되어 내용을 확인할 수 없다고 먼저 답한다. "
                + "작년 공지나 이름이 다른 기관의 공지를 물어본 공지처럼 답하지 않고, 원문을 확인하라고도 하지 않는다.";
    }

    private String describe(Found found) {
        List<String> notices = new ArrayList<>();
        if (found.isPartial()) {
            notices.add("검색어 전체와 맞는 공지는 없어 일부 단어만 맞는 공지를 찾았다. 물어본 공지가 맞는지 제목을 확인한다.");
        }
        LocalDate oldest = LocalDate.now().minusDays(OLD_DAYS);
        if (found.announcements().stream().allMatch(item -> item.getAnnouncementDate().isBefore(oldest))) {
            notices.add("모두 " + OLD_DAYS + "일이 넘은 지난 공지다. 현재 정보처럼 답하지 말고, 최근 공지는 없다고 먼저 밝힌다.");
        }
        return notices.isEmpty() ? null : String.join(" ", notices);
    }

    /**
     * 원문을 열어 학교가 지운 공지를 빼고, 빈자리는 다시 찾아 채운다. 지운 공지는 저장되어 다음 검색부터 나오지 않는다.
     * 원문을 기다리는 동안 DB 연결을 잡지 않도록 찾을 때만 트랜잭션을 연다.
     */
    private Object searchExisting(Query search, boolean isOngoing, ChatToolSession session) {
        long deadline = System.nanoTime() + (isOngoing ? PERIOD_TIME_LIMIT : DELETED_TIME_LIMIT).toNanos();
        Map<Integer, List<String>> periods = new HashMap<>();
        Set<Integer> deleted = new HashSet<>();
        while (true) {
            Object result = transaction.execute(ignored -> search.run(session));
            if (!(result instanceof AnnouncementSearch found)) {
                return result;
            }
            if (isOngoing && periods.isEmpty()) {
                session.showStatus("신청 기간을 확인하고 있어요");
            }
            int deletedBefore = deleted.size();
            for (AnnouncementItem item : found.announcements()) {
                Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
                if (!periods.containsKey(item.number()) && remaining.compareTo(Duration.ZERO) > 0) {
                    periods.put(item.number(), findPeriods(item, remaining, deleted, session));
                }
            }
            if (deleted.size() == deletedBefore) {
                // 지웠다는 표시를 저장하지 못했으면 다시 찾아도 나온다.
                AnnouncementSearch existing = found.without(deleted);
                return isOngoing ? withPeriods(existing, periods) : existing;
            }
        }
    }

    /** 게시일만으로는 AI가 진행 중인지 알 수 없어 본문의 기간을 붙인다. */
    private AnnouncementSearch withPeriods(AnnouncementSearch search, Map<Integer, List<String>> periods) {
        List<AnnouncementItem> items = search.announcements()
                .stream()
                .map(item -> item.withPeriods(periods.getOrDefault(item.number(), PERIOD_UNKNOWN)))
                .toList();
        String notice = "periods와 현재 시각을 비교해 끝나지 않은 것만 진행 중이라고 답한다. 끝난 것은 빼고, "
                + "기간을 확인하지 못한 것은 확인이 필요하다고 따로 말한다. "
                + "'" + AnnouncementPeriod.OTHER_DATE.strip() + "'로 시작하는 날짜만 보고 진행 중이라고 하지 않는다. "
                + "'28일까지'처럼 월이 없으면 postedDate 뒤에 처음 오는 그 날짜로 보고, '오늘까지'는 postedDate로 본다."
                + (items.size() < AnnouncementFinder.MAX_ONGOING_RESULTS ? ""
                : " 최신 " + items.size() + "건만 확인했으므로 더 있을 수 있다고 덧붙인다.");
        return new AnnouncementSearch(
                search.notice() == null ? notice : search.notice() + " " + notice, items, search.deleted());
    }

    /** @param deleted 학교가 지운 공지면 번호를 넣는다 */
    private List<String> findPeriods(AnnouncementItem item, Duration timeLimit, Set<Integer> deleted,
                                     ChatToolSession session) {
        try {
            Announcement announcement = session.findAnnouncementId(item.number())
                    .flatMap(announcementRepository::findById)
                    .orElseThrow();
            AnnouncementContent content = contentReader.read(announcement, timeLimit).orElse(null);
            if (content == null) {
                return PERIOD_UNKNOWN;
            }
            if (content.isDeleted()) {
                deleted.add(item.number());
                session.excludeDeleted(announcement.getId());
            }
            return toPeriods(announcement, content);
        } catch (RuntimeException exception) {
            log.warn("[ChatTools] 공지 기간 확인 실패.", exception);
            return PERIOD_UNKNOWN;
        }
    }

    private List<String> toPeriods(Announcement announcement, AnnouncementContent content) {
        List<String> periods = new ArrayList<>(AnnouncementPeriod.findLines(content.getContent()));
        if (AnnouncementContentReader.isOutdated(content, announcement)) {
            periods.add(describeOutdated(content));
        }
        return periods;
    }

    private String describeOutdated(AnnouncementContent content) {
        return "원문에 연결하지 못해 " + formatDate(content.getFetchedAt().toLocalDate())
                + "에 읽은 내용이다. 그 뒤에 바뀌었을 수 있으니 원문을 확인하라고 안내한다.";
    }

    private AnnouncementItem toAnnouncementItem(Announcement announcement, ChatToolSession session) {
        String board = announcement.getDepartment() == null
                ? announcement.getCategory().getCategoryName() : announcement.getDepartment().getName();
        String campus = announcement.getCampus() == Campus.ALL ? null : announcement.getCampus().getName();
        return new AnnouncementItem(session.numberOf(announcement.getId()), announcement.getAnnouncementTitle(),
                formatDate(announcement.getAnnouncementDate()), board, campus, null);
    }

    private AnnouncementDetail toAnnouncementDetail(Announcement announcement, AnnouncementContent content) {
        List<String> attachments = content.getAttachmentNames();
        List<String> notices = new ArrayList<>();
        if (AnnouncementContentReader.isOutdated(content, announcement)) {
            notices.add(describeOutdated(content));
        }
        if (!StringUtils.hasText(content.getContent())) {
            notices.add("본문이 이미지나 첨부파일로만 되어 있어 읽을 수 없다. 내용을 추측하지 말고 원문을 확인하라고 안내한다.");
        } else if (content.isHasImage() || !attachments.isEmpty()) {
            notices.add("이미지와 첨부파일의 내용은 읽지 못했다. 물어본 내용이 본문에 없으면 원문을 확인하라고 안내한다.");
        }
        List<String> mismatches = StringUtils.hasText(content.getContent())
                ? AnnouncementWeekday.findMismatches(content.getContent(), announcement.getAnnouncementDate()) : List.of();
        if (!mismatches.isEmpty()) {
            notices.add("본문에 날짜와 요일이 맞지 않는 곳이 있다: " + String.join(", ", mismatches)
                    + ". 이 날짜를 말할 때는 적힌 대로 전하고, 공지의 날짜와 요일이 서로 맞지 않으니 문의처에 확인하라고 알린다.");
        }
        return new AnnouncementDetail(announcement.getAnnouncementTitle(),
                formatDate(announcement.getAnnouncementDate()),
                notices.isEmpty() ? null : String.join(" ", notices), content.getContent(), attachments, IF_NOT_FOUND);
    }

    private Object query(ToolContext context, String status, Query query) {
        return run(context, status, session -> transaction.execute(ignored -> query.run(session)));
    }

    /** 내부 오류 내용이 AI를 거쳐 답변에 나오지 않도록 정해진 문구만 돌려준다. */
    private Object run(ToolContext context, String status, Query query) {
        ChatToolSession session = ChatToolSession.from(context);
        session.showStatus(status);
        try {
            return query.run(session);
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
            return new Notice("앱의 학사일정에 이 단어가 들어간 일정이 없다. "
                    + "일정이 공지로만 올라오기도 하므로 같은 단어로 search_announcements를 부른다. "
                    + "다른 달의 학사일정을 하나씩 찾아보지 않는다.");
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

    /**
     * @param deleted 물어본 공지가 지워졌다는 안내. 다른 안내에 묻혀 비슷한 공지로 답하지 않도록 맨 뒤에 둔다.
     */
    record AnnouncementSearch(String notice, List<AnnouncementItem> announcements, String deleted) {

        AnnouncementSearch without(Set<Integer> numbers) {
            return new AnnouncementSearch(notice, announcements.stream()
                    .filter(item -> !numbers.contains(item.number()))
                    .toList(), deleted);
        }
    }

    /**
     * @param periods 본문에서 찾은 신청 기간. 진행 중인 공지를 찾을 때만 있다.
     */
    record AnnouncementItem(int number, String title, String postedDate, String board, String campus,
                            List<String> periods) {

        AnnouncementItem withPeriods(List<String> found) {
            return new AnnouncementItem(number, title, postedDate, board, campus, found);
        }
    }

    /**
     * @param ifNotFound 본문 하나만 읽고 없다고 답하지 않도록 본문 바로 뒤에 두는 안내
     */
    record AnnouncementDetail(String title, String postedDate, String notice, String content, List<String> attachments,
                              String ifNotFound) {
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
