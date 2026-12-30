package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.controller.dto.menu.CafeteriaMealListResponse;
import com.woopaca.likeknu.controller.dto.menu.MealListResponse;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleSearchResponse;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementAttachmentContent;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.entity.AnnouncementImageContent;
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
import com.woopaca.likeknu.service.chat.ShuttleOperationFinder.Operation;
import com.woopaca.likeknu.service.chat.ShuttleOperationFinder.OperationNotice;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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
    private static final String IF_NOT_FOUND_IN_ASKED = "학생이 보면서 묻는 공지다. 물어본 내용이 이 본문에 없으면 "
            + "이 공지에는 적혀 있지 않다고 답하고, 원문을 확인하라고 안내한다. 다른 공지의 내용으로 대신 답하지 않는다.";
    private static final String IF_NOT_FOUND_IN_BODY = "물어본 내용이 이 본문에 없으면 아직 답하지 않는다. read_attachments로 "
            + "이 공지의 첨부파일을 읽은 뒤에 답한다.";
    private static final String IMAGE_STATUS = "이미지를 읽고 있어요";
    private static final String REFUND_NOTICE = "'" + AnnouncementRefund.MARK
            + "'은 앱이 붙인 설명이다. 그대로 옮겨 적지 말고 내용에 맞게 답한다.";
    /** 본문이 이보다 짧으면 대부분 자세한 내용이 첨부파일이나 이미지에 있어 함께 읽는다. */
    private static final int SHORT_CONTENT = 200;
    /** 접수 기간이 긴 공모전도 대부분 들어오는 기간 */
    private static final int ONGOING_DAYS = 90;
    static final int OLD_DAYS = 180;
    /** 학생이 쓰는 말과 학사일정에 적힌 말이 다른 경우 */
    private static final Map<String, String> SCHEDULE_WORDS = Map.ofEntries(
            Map.entry("등록금", "등록"),
            Map.entry("등록금납부", "등록"),
            Map.entry("졸업", "학위수여식"),
            Map.entry("졸업식", "학위수여식"),
            Map.entry("시험", "고사"),
            Map.entry("중간시험", "중간고사"),
            Map.entry("기말시험", "기말고사"),
            Map.entry("휴학", "복학"),
            Map.entry("수강정정", "수강신청 변경"),
            Map.entry("수강취소", "수강포기"),
            Map.entry("수강철회", "수강포기"),
            Map.entry("방학", "종강"),
            Map.entry("여름방학", "1학기 종강"),
            Map.entry("겨울방학", "2학기 종강"));
    /** 바꾼 말로 찾을 때 일정 이름에 없어도 되는 말 */
    private static final Set<String> IGNORED_SCHEDULE_WORDS = Set.of("날짜", "일정", "기간", "일자", "일시", "언제", "납부");
    /** 다른 학과를 말하면서 학생 자신의 학과를 묻는 말 */
    private static final Pattern OWN_DEPARTMENT = Pattern.compile("(우리|저희|내|제)\\s*(학과|학부|과(?![가-힣]*목|제|정))");
    /** 생활관이 입실 신청을 따로 받는 대상 */
    private static final Pattern DORMITORY_APPLICANT = Pattern.compile("정시|수시|편입|신입생");
    private static final Pattern DORMITORY_WORD = Pattern.compile("기숙사|생활관|입실|입사");
    /** 모든 대상의 입실 신청 일정을 미리 알리는 공지의 제목에 있는 말 */
    private static final String DORMITORY_SCHEDULE = "생활관 선발 일정";
    private static final String DORMITORY_SCHEDULE_NOTICE = "물어본 대상의 최근 생활관 공지는 없어, 모든 대상의 일정이 함께 적힌 "
            + "'선발 일정' 공지를 결과에 넣었다. 아직 답하지 말고 이 공지의 본문과 첨부파일을 읽은 뒤, 예정된 일정이라고 밝혀 답한다. "
            + "지난 학년도 공지의 기간으로 답하지 않는다.";
    private static final Pattern FRACTION = Pattern.compile("(\\d{1,3})\\s*분의\\s*(\\d{1,3})");
    private static final Duration PERIOD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final Duration DELETED_TIME_LIMIT = Duration.ofSeconds(3);
    private static final Duration OPERATION_TIME_LIMIT = Duration.ofSeconds(3);
    private static final List<String> PERIOD_UNKNOWN = List.of(AnnouncementPeriod.UNKNOWN);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final CafeteriaRepository cafeteriaRepository;
    private final ShuttleRepository shuttleRepository;
    private final MenuService menuService;
    private final ScheduleService scheduleService;
    private final AnnouncementFinder announcementFinder;
    private final AnnouncementContentReader contentReader;
    private final AnnouncementAttachmentReader attachmentReader;
    private final AnnouncementImageReader imageReader;
    private final ShuttleOperationFinder shuttleOperationFinder;
    private final AnnouncementRepository announcementRepository;
    private final DepartmentRepository departmentRepository;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public ChatTools(CafeteriaRepository cafeteriaRepository, ShuttleRepository shuttleRepository,
                     MenuService menuService, ScheduleService scheduleService,
                     AnnouncementFinder announcementFinder, AnnouncementContentReader contentReader,
                     AnnouncementAttachmentReader attachmentReader, AnnouncementImageReader imageReader,
                     ShuttleOperationFinder shuttleOperationFinder,
                     AnnouncementRepository announcementRepository,
                     DepartmentRepository departmentRepository,
                     PlatformTransactionManager transactionManager, Clock clock) {
        this.cafeteriaRepository = cafeteriaRepository;
        this.shuttleRepository = shuttleRepository;
        this.menuService = menuService;
        this.scheduleService = scheduleService;
        this.announcementFinder = announcementFinder;
        this.contentReader = contentReader;
        this.attachmentReader = attachmentReader;
        this.imageReader = imageReader;
        this.shuttleOperationFinder = shuttleOperationFinder;
        this.announcementRepository = announcementRepository;
        this.departmentRepository = departmentRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setReadOnly(true);
        this.clock = clock;
    }

    @Tool(name = "get_meals", description = """
            교내 식당의 식단과 운영 시간을 조회한다. 오늘을 포함해 7일치(오늘부터 6일 뒤까지) 식단만 있다. \
            여러 날을 물으면 date에 첫날, days에 일수를 넣어 한 번에 조회한다.""")
    public Object getMeals(
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            @ToolParam(required = false, description = "조회할 첫날(yyyy-MM-dd). 비우면 오늘") String date,
            @ToolParam(required = false, description = "조회할 일수(1~7). 비우면 1") Integer days,
            ToolContext context
    ) {
        return query(context, "학식 메뉴를 찾고 있어요", session -> {
            LocalDate today = LocalDate.now(clock);
            LocalDate start = StringUtils.hasText(date) ? correctYear(LocalDate.parse(date.strip()), today) : today;
            LocalDate end = start.plusDays(days == null ? 0 : Math.max(1, Math.min(days, MEAL_DAYS)) - 1L);
            LocalDate lastDate = today.plusDays(MEAL_DAYS - 1);
            if (end.isBefore(today) || start.isAfter(lastDate)) {
                return new Notice("물어본 날짜는 " + formatDate(start) + "이다. 앱에는 오늘 " + formatDate(today) + "부터 " + formatDate(lastDate) + "까지의 식단만 있다.");
            }

            List<Campus> campuses = resolveCampuses(campus, session);
            List<CafeteriaMeals> cafeterias = campuses.stream()
                    .flatMap(target -> cafeteriaRepository.findByCampus(target).stream())
                    .sorted(Comparator.comparing(Cafeteria::getCampus)
                            .thenComparing(Cafeteria::getSequence, Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(cafeteria -> toCafeteriaMeals(cafeteria, start, end))
                    .toList();
            campuses.forEach(target -> session.addSource(ChatSource.of(Type.MEAL, target.getName() + " 식단", target)));
            return new Meals(describeMealRange(start, end, lastDate), cafeterias);
        });
    }

    @Tool(name = "get_shuttles", description = """
            학교 셔틀버스(순환버스, 무료등교버스)의 노선, 전체 시간표, 다음 출발 시각과 운행 종료 여부를 조회한다. \
            시내버스 정보는 없다.""")
    public Object getShuttles(
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            ToolContext context
    ) {
        // 운행 공지의 원문을 기다리는 동안 DB 연결을 잡지 않도록 시간표를 찾을 때만 트랜잭션을 연다.
        return run(context, "셔틀버스 시간을 찾고 있어요", session -> {
            List<Campus> campuses = resolveCampuses(campus, session);
            List<ShuttleRoute> routes = transaction.execute(ignored -> campuses.stream()
                    .flatMap(target -> shuttleRepository.findByCampusesContains(target).stream())
                    .distinct()
                    .sorted(Comparator.comparing(Shuttle::getSequence))
                    .map(this::toRoute)
                    .toList());
            Map<String, Operation> operations = routes.stream()
                    .map(ShuttleRoute::type)
                    .distinct()
                    .map(type -> shuttleOperationFinder.find(type, OPERATION_TIME_LIMIT))
                    .collect(Collectors.toMap(Operation::bus, Function.identity(), (a, b) -> a, LinkedHashMap::new));
            campuses.forEach(target -> session.addSource(ChatSource.of(Type.SHUTTLE, target.getName() + " 셔틀버스", target)));
            operations.values()
                    .stream()
                    .map(Operation::endAnnouncement)
                    .filter(Objects::nonNull)
                    .forEach(announcement -> session.addNoticeSource(ChatSource.announcement(announcement)));
            return new Shuttles(
                    "routes는 학기 중 시간표다. 답하기 전에 같은 bus의 operations를 확인한다. "
                            + "운행하지 않는 날의 시각은 학기 중 시간표라고 밝히고, 그날 운행한다고 말하지 않는다. "
                            + "'안내 예정'인 시기는 공지가 올라오는 때이므로 그때 운행을 다시 시작한다고 말하지 않는다. "
                            + "문의처는 같은 bus의 notices에 적힌 것만 말한다. "
                            + "공휴일 운행 여부는 앱에 없으므로 공휴일에는 다를 수 있다고 안내한다.",
                    operations.values().stream()
                            .map(operation -> new ShuttleOperation(operation.bus(), operation.status(), operation.notices()))
                            .toList(),
                    routes.stream()
                            .map(route -> route.during(operations.get(route.bus())))
                            .toList());
        });
    }

    @Tool(name = "search_schedules", description = """
            학사일정을 조회한다. 일정에는 날짜만 있고 몇 시까지인지는 없다. \
            특정 일정을 물으면 keyword, 어느 달의 일정을 물으면 yearMonth를 넣는다. \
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
                    ? YearMonth.parse(yearMonth.strip()) : YearMonth.now(clock)).schedules());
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
        LocalDate since = isOngoing ? LocalDate.now(clock).minusDays(ONGOING_DAYS) : null;
        Query search = session -> {
            Campus target = campus == null ? session.campus() : campus;
            if (StringUtils.hasText(departmentName)) {
                List<Department> departments = announcementFinder.findDepartments(departmentName);
                if (departments.size() == 1) {
                    return OWN_DEPARTMENT.matcher(session.question()).find()
                            ? searchDepartments(keyword, departments.get(0), since, session)
                            : searchDepartment(keyword, departments.get(0), since, session);
                }
                return departments.isEmpty()
                        ? new Notice("앱에 이 이름의 학과가 없다. 정확한 학과 이름을 물어본다.")
                        : new Notice("이름이 비슷한 학과가 여럿이다. 어느 학과인지 물어본다: " + String.join(", ",
                        departments.stream().map(Department::getName).toList()));
            }
            // AI가 학과 이름을 빠뜨리면 학과 공지를 놓치므로, 질문에 학과 이름이 있으면 그 학과의 공지도 찾는다.
            Optional<Department> mentioned = announcementFinder.findMentionedDepartment(session.question());
            if (mentioned.isPresent() && category == Category.DEPARTMENT) {
                return searchDepartments(keyword, mentioned.get(), since, session);
            }
            List<Long> selected = session.departmentId() == null ? List.of() : List.of(session.departmentId());
            if (mentioned.isPresent() && (category == null || category == Category.STUDENT_NEWS)) {
                // 다른 학과를 말해도 내 학과의 공지를 묻는 것일 수 있다. 어느 학과의 공지인지는 결과의 board로 구분한다.
                List<Long> departments = Stream.concat(Stream.of(mentioned.get().getId()),
                        category == null ? selected.stream() : Stream.empty()).distinct().toList();
                Object result = search(keyword, new Scope(target, null, departments, false, since), session);
                return departments.size() == 1 ? result : withSelectedDepartment(result,
                        departmentRepository.findById(session.departmentId()).orElseThrow());
            }
            if (category != Category.DEPARTMENT) {
                return withOwnDepartment(search(keyword, new Scope(target, category, selected, false, since), session),
                        session);
            }
            if (session.departmentId() == null) {
                session.addSource(ChatSource.of(Type.DEPARTMENT_SELECT, "학과 선택", null));
                return new Notice("학생이 앱에서 학과를 고르지 않았다. 질문에 학과 이름이 있으면 그 이름을 departmentName에 넣어 "
                        + "다시 찾는다. 없으면 학과를 고르거나 학과 이름을 알려 달라고 안내한다.");
            }
            return withOwnDepartment(searchDepartment(keyword,
                    departmentRepository.findById(session.departmentId()).orElseThrow(), since, session), session);
        };
        return run(context, "공지를 찾고 있어요", session -> searchExisting(search, isOngoing, session));
    }

    @Tool(name = "read_announcement", description = """
            search_announcements에서 찾은 공지의 본문과 이미지의 글자를 읽는다. 신청 기간, 대상, 금액, 방법처럼 제목만으로 \
            알 수 없는 내용이나 공지 이미지를 물으면 쓴다.""")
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
                    .<Object>map(content -> toAnnouncementDetail(announcement, content, session))
                    .orElseGet(() -> new Notice("지금은 이 공지의 본문을 읽을 수 없다. 제목과 날짜만 알려 주고, "
                            + "내용은 답변 아래의 원문에서 확인하라고 안내한다."));
        });
    }

    @Tool(name = "read_attachments", description = """
            공지에 붙은 PDF, 한글, 워드, 엑셀, 파워포인트 문서와 압축 파일 안에 든 문서의 글자를 읽는다. jpg, png 같은 이미지는 읽지 못한다. \
            read_announcement로 읽은 본문에 물어본 내용이 없고, 첨부파일을 아직 읽지 않았다고 나올 때만 쓴다.""")
    public Object readAttachments(
            @ToolParam(description = "search_announcements 결과의 number") int number,
            ToolContext context
    ) {
        return run(context, "첨부파일을 읽고 있어요", session -> {
            Announcement announcement = session.findAnnouncementId(number)
                    .flatMap(announcementRepository::findById)
                    .orElse(null);
            if (announcement == null) {
                return new Notice("이 번호의 공지가 없다. 먼저 search_announcements로 찾는다.");
            }
            session.addSource(ChatSource.announcement(announcement));
            AnnouncementAttachmentContent attachment = attachmentReader.read(announcement).orElse(null);
            List<String> notices = new ArrayList<>(describeAttachment(attachment));
            String original = attachment == null ? "" : attachment.getContent();
            notices.addAll(describeMismatches(original, announcement));
            String text = AnnouncementRefund.describeAttachment(
                    original, announcement.getAnnouncementDate(), LocalDate.now(clock));
            if (!text.equals(original)) {
                notices.add(REFUND_NOTICE);
            }
            return new AttachmentDetail(announcement.getAnnouncementTitle(),
                    formatDate(announcement.getAnnouncementDate()), notices.isEmpty() ? null : String.join(" ", notices),
                    addPercents(text), ifNotFound(announcement, session));
        });
    }

    @Tool(name = "read_images", description = """
            공지 이미지의 글자를 읽는다. 학생이 이미지에 적힌 내용을 물었고, read_announcement 결과에 이미지를 아직 읽지 \
            않았다고 나올 때만 쓴다.""")
    public Object readImages(
            @ToolParam(description = "search_announcements 결과의 number") int number,
            ToolContext context
    ) {
        return run(context, IMAGE_STATUS, session -> {
            Announcement announcement = session.findAnnouncementId(number)
                    .flatMap(announcementRepository::findById)
                    .orElse(null);
            if (announcement == null) {
                return new Notice("이 번호의 공지가 없다. 먼저 search_announcements로 찾는다.");
            }
            session.addSource(ChatSource.announcement(announcement));
            if (AnnouncementAttachmentReader.isPeopleListTitle(announcement.getAnnouncementTitle())) {
                return new Notice(describePeopleList(announcement, session));
            }
            AnnouncementImageContent image = readImages(announcement, session).orElse(null);
            List<String> notices = new ArrayList<>(describeImage(image));
            String original = image == null ? "" : image.getContent();
            notices.addAll(describeMismatches(original, announcement));
            String text = AnnouncementRefund.describeAttachment(
                    original, announcement.getAnnouncementDate(), LocalDate.now(clock));
            if (!text.equals(original)) {
                notices.add(REFUND_NOTICE);
            }
            return new ImageDetail(announcement.getAnnouncementTitle(),
                    formatDate(announcement.getAnnouncementDate()), notices.isEmpty() ? null : String.join(" ", notices),
                    addPercents(text), ifNotFound(announcement, session));
        });
    }

    private static String ifNotFound(Announcement announcement, ChatToolSession session) {
        return session.isAsked(announcement.getId()) ? IF_NOT_FOUND_IN_ASKED : IF_NOT_FOUND;
    }

    /** 질문에 나온 학과와 학생이 고른 학과를 함께 찾는다. */
    private Object searchDepartments(String keyword, Department mentioned, LocalDate since, ChatToolSession session) {
        Department selected = session.departmentId() == null || session.departmentId().equals(mentioned.getId())
                ? null : departmentRepository.findById(session.departmentId()).orElse(null);
        if (selected == null || !isCollected(selected)) {
            return searchDepartment(keyword, mentioned, since, session);
        }
        if (isCollected(mentioned)) {
            return withSelectedDepartment(search(keyword, new Scope(Campus.ALL, null,
                    List.of(mentioned.getId(), selected.getId()), true, since), session), selected);
        }
        Notice uncollected = (Notice) searchDepartment(keyword, mentioned, since, session);
        return searchDepartment(keyword, selected, since, session) instanceof AnnouncementSearch found
                ? new AnnouncementSearch(uncollected.notice() + " 아래는 학생이 고른 " + selected.getName() + " 공지다."
                + (found.notice() == null ? "" : " " + found.notice()), found.announcements(), found.deleted())
                : uncollected;
    }

    /** AI는 학생이 고른 학과를 모르므로, 여러 학과의 공지가 섞이면 어느 것이 학생의 학과인지 알린다. */
    private Object withSelectedDepartment(Object result, Department selected) {
        if (!(result instanceof AnnouncementSearch found)) {
            return result;
        }
        String notice = "학생이 고른 학과는 " + selected.getName() + "다. '우리 과'는 이 학과를 뜻하며, 어느 학과의 공지인지는 board에 있다.";
        return new AnnouncementSearch(found.notice() == null ? notice : notice + " " + found.notice(),
                found.announcements(), found.deleted());
    }

    /** 학생의 학과인지 모르면 본문을 읽지 않고 "이 학과 학생이라면 확인해 보세요"라고만 하거나, 어느 학과인지 되묻는다. */
    private Object withOwnDepartment(Object result, ChatToolSession session) {
        if (session.departmentId() == null || !(result instanceof AnnouncementSearch found)) {
            return result;
        }
        Department selected = departmentRepository.findById(session.departmentId()).orElseThrow();
        if (found.announcements().stream().noneMatch(item -> item.board().equals(selected.getName()))) {
            return result;
        }
        String notice = "학생이 고른 학과는 " + selected.getName() + "다. board가 " + selected.getName() + "인 공지는 학생 본인의 학과 "
                + "공지이므로, 질문과 관련 있으면 먼저 본문을 읽어 답한다. 학과를 되묻거나 '이 학과 학생이라면'이라고 하지 않는다.";
        return new AnnouncementSearch(found.notice() == null ? notice : notice + " " + found.notice(),
                found.announcements(), found.deleted());
    }

    private boolean isCollected(Department department) {
        return department.isCollecting() && department.getLastCollectedAt() != null;
    }

    private Object searchDepartment(String keyword, Department department, LocalDate since,
                                    ChatToolSession session) {
        if (!isCollected(department)) {
            session.addSource(ChatSource.departmentHomepage(department));
            return new Notice(department.getName() + " 공지는 앱에 아직 없다. 공지가 없다는 뜻이 아니다. "
                    + "답변 아래의 학과 홈페이지에서 확인하라고 안내한다.");
        }
        return search(keyword, new Scope(Campus.ALL, null, List.of(department.getId()), true, since), session);
    }

    private Object search(String keyword, Scope scope, ChatToolSession session) {
        Found found = announcementFinder.find(keyword, scope);
        Optional<Announcement> dormitorySchedule = findDormitorySchedule(keyword, scope, found);
        if (dormitorySchedule.isPresent()) {
            found = new Found(Stream.concat(dormitorySchedule.stream(), found.announcements().stream())
                    .distinct().limit(scope.limit()).toList(), found.isPartial());
        }
        return toSearchResult(keyword, scope, found, dormitorySchedule.isPresent(), session);
    }

    private Object toSearchResult(String keyword, Scope scope, Found found, boolean hasDormitorySchedule,
                                  ChatToolSession session) {
        session.suggestSources(found.announcements()
                .stream()
                .map(ChatSource::announcement)
                .toList());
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
        String notice = Stream.of(describe(found), hasDormitorySchedule ? DORMITORY_SCHEDULE_NOTICE : null)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(" "));
        return new AnnouncementSearch(notice.isEmpty() ? null : notice,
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

    /**
     * 정시 합격자처럼 대상별 공지가 아직 없을 때, 모든 대상의 일정이 함께 적힌 공지를 놓치지 않게 한다.
     * 생활관 게시판에는 다른 캠퍼스의 글로만 올라오기도 해서 게시판을 가리지 않고 찾는다.
     */
    private Optional<Announcement> findDormitorySchedule(String keyword, Scope scope, Found found) {
        if (keyword == null || scope.onlyDepartment()
                || scope.category() != Category.DORMITORY && !DORMITORY_WORD.matcher(keyword).find()) {
            return Optional.empty();
        }
        LocalDate oldest = LocalDate.now(clock).minusDays(OLD_DAYS);
        boolean isMissing = DORMITORY_APPLICANT.matcher(keyword)
                .results()
                .map(MatchResult::group)
                .anyMatch(applicant -> found.announcements().stream().noneMatch(item ->
                        !item.getAnnouncementDate().isBefore(oldest)
                                && item.getAnnouncementTitle().contains(applicant)));
        if (!isMissing) {
            return Optional.empty();
        }
        Found schedules = announcementFinder.find(DORMITORY_SCHEDULE,
                new Scope(scope.campus(), null, List.of(), false, null));
        return schedules.isPartial() ? Optional.empty() : schedules.announcements()
                .stream()
                .filter(item -> !item.getAnnouncementDate().isBefore(oldest))
                .findFirst();
    }

    private String describe(Found found) {
        List<String> notices = new ArrayList<>();
        if (found.isPartial()) {
            notices.add("검색어 전체와 맞는 공지는 없어 일부 단어만 맞는 공지를 찾았다. 물어본 공지가 맞는지 제목을 확인한다.");
        }
        LocalDate oldest = LocalDate.now(clock).minusDays(OLD_DAYS);
        if (found.announcements().stream().allMatch(item -> item.getAnnouncementDate().isBefore(oldest))) {
            notices.add("이 검색어로 찾은 것은 모두 " + OLD_DAYS + "일이 넘은 지난 공지다. 검색어에 '신청', '기간', '안내'가 있으면 "
                    + "빼고 한 번 더 찾는다. 그래도 지난 공지뿐이면 현재 정보처럼 답하지 말고, 최근 공지를 찾지 못했다고 먼저 밝힌다.");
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
                : " 최신 공지 " + items.size() + "건만 확인했으므로 '하나 있다'거나 '이것뿐이다'라고 단정하지 않는다. "
                + "최근 공지 " + items.size() + "건에서 찾은 것이고 더 있을 수 있다고 답변 첫머리에 밝힌다. 주제 없이 물었으면 "
                + "장학금, 공모전처럼 주제를 정해 물으면 더 찾을 수 있다고 안내한다.");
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
        periods.addAll(describeMismatches(String.join("\n", periods), announcement));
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

    private AnnouncementDetail toAnnouncementDetail(Announcement announcement, AnnouncementContent content,
                                                    ChatToolSession session) {
        List<String> attachments = content.getAttachmentNames();
        boolean hasText = StringUtils.hasText(content.getContent());
        boolean isReadable = attachments.stream().anyMatch(AnnouncementAttachmentReader::isReadable);
        boolean isRead = isReadable && content.getContent().length() <= SHORT_CONTENT;
        List<String> notices = new ArrayList<>();
        if (AnnouncementContentReader.isOutdated(content, announcement)) {
            notices.add(describeOutdated(content));
        }
        boolean isPeopleList = AnnouncementAttachmentReader.isPeopleListTitle(announcement.getAnnouncementTitle());
        boolean isImageRead = content.isHasImage() && !isPeopleList && content.getContent().length() <= SHORT_CONTENT;
        CompletableFuture<Optional<AnnouncementImageContent>> images = isImageRead
                ? startReadingImages(announcement, session) : CompletableFuture.completedFuture(Optional.empty());
        String attachmentText = null;
        if (isRead) {
            session.showStatus("첨부파일을 읽고 있어요");
            AnnouncementAttachmentContent attachment = attachmentReader.read(announcement).orElse(null);
            attachmentText = attachment == null || attachment.getContent().isEmpty() ? null : attachment.getContent();
            notices.addAll(describeAttachment(attachment));
        } else if (isReadable) {
            notices.add("첨부파일은 아직 읽지 않았다. 물어본 내용이 본문에 없으면 read_attachments로 읽는다.");
        } else if (hasText && !attachments.isEmpty()) {
            notices.add("첨부파일의 내용은 읽지 못했다. 물어본 내용이 본문에 없으면 원문을 확인하라고 안내한다.");
        }
        AnnouncementImageContent image = images.join().orElse(null);
        String imageText = image == null || image.getContent().isEmpty() ? null : image.getContent();
        if (content.isHasImage() && isPeopleList) {
            notices.add(describePeopleList(announcement, session));
        } else if (!hasText && attachmentText == null && imageText == null) {
            notices.add("본문이 이미지나 첨부파일로만 되어 있어 읽을 수 없다. 내용을 추측하지 말고 원문을 확인하라고 안내한다.");
        } else if (content.isHasImage() && !isImageRead) {
            notices.add("이미지는 아직 읽지 않았다. 학생이 이미지에 적힌 내용을 물었으면 read_images로 읽는다.");
        } else if (content.isHasImage()) {
            notices.addAll(describeImage(image));
        }
        notices.addAll(describeMismatches(Stream.of(content.getContent(), attachmentText, imageText)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n")), announcement));
        String described = AnnouncementRefund.describe(content.getContent(), announcement.getAnnouncementDate(),
                LocalDate.now(clock));
        String describedAttachment = AnnouncementRefund.describeAttachment(
                attachmentText, announcement.getAnnouncementDate(), LocalDate.now(clock));
        String describedImage = AnnouncementRefund.describeAttachment(
                imageText, announcement.getAnnouncementDate(), LocalDate.now(clock));
        if (!Objects.equals(described, content.getContent()) || !Objects.equals(describedAttachment, attachmentText)
                || !Objects.equals(describedImage, imageText)) {
            notices.add(REFUND_NOTICE);
        }
        String text = addPercents(described);
        if (!Objects.equals(text, described)) {
            notices.add("본문의 비율 옆 '(약 83%)' 같은 값은 앱이 계산해 붙였다. 비율은 모두 전체보다 적은 금액이다.");
        }
        return new AnnouncementDetail(announcement.getAnnouncementTitle(),
                formatDate(announcement.getAnnouncementDate()),
                notices.isEmpty() ? null : String.join(" ", notices), text, attachments, addPercents(describedAttachment),
                addPercents(describedImage),
                isReadable && !isRead ? IF_NOT_FOUND_IN_BODY : ifNotFound(announcement, session));
    }

    /** 읽지 않은 것을 읽지 못했다고 하면 AI가 이미지를 아예 읽을 수 없다고 답한다. */
    private static String describePeopleList(Announcement announcement, ChatToolSession session) {
        return "이 공지의 이미지는 이름이 나열된 명단일 수 있어 읽지 않았다. 이미지를 읽을 수 없다고 하지 말고, 이 공지의 이미지는 명단일 수 "
                + "있어 읽지 않는다고 말한다. 내용을 추측하지 말고 원문을 확인하라고 안내한다."
                + (session.isAsked(announcement.getId()) ? ""
                : " 답하기 전에 같은 행사의 모집이나 안내 공지를 찾아 read_announcement로 읽고, 거기에 있는 내용을 알려 준다.");
    }

    /** 첨부파일을 기다리는 동안 함께 읽는다. */
    private CompletableFuture<Optional<AnnouncementImageContent>> startReadingImages(
            Announcement announcement, ChatToolSession session) {
        session.showStatus(IMAGE_STATUS);
        return Mono.fromCallable(() -> readImages(announcement, session))
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorReturn(Optional.empty())
                .toFuture();
    }

    /** @return 이미지의 글자. 이 답변에서 이미지를 기다릴 수 있는 시간을 다 썼거나 읽지 못했으면 비어 있다. */
    private Optional<AnnouncementImageContent> readImages(Announcement announcement, ChatToolSession session) {
        long startedAt = System.nanoTime();
        try {
            return imageReader.read(announcement, session.meter(), session.imageWait());
        } finally {
            session.waitedForImages(Duration.ofNanos(System.nanoTime() - startedAt));
        }
    }

    /** @param image 이미지를 읽지 못했으면 null */
    private static List<String> describeImage(AnnouncementImageContent image) {
        if (image == null || image.getContent().isEmpty() && image.getUnreadCount() > 0) {
            return List.of("이미지의 내용은 읽지 못했다. 물어본 내용이 없으면 원문을 확인하라고 안내한다.");
        }
        List<String> notices = new ArrayList<>();
        if (image.getFetchedAt().isBefore(LocalDateTime.now().minus(AnnouncementContentReader.EXPIRY))) {
            notices.add("이미지는 " + formatDate(image.getFetchedAt().toLocalDate())
                    + "에 읽은 내용이다. 그 뒤에 바뀌었을 수 있으니 원문을 확인하라고 안내한다.");
        }
        if (!image.getContent().isEmpty()) {
            notices.add("imageContent는 공지 이미지에서 옮긴 글자라 틀린 글자가 있을 수 있다. 표는 '|'로 칸을 나눴으니 첫 행의 "
                    + "제목과 같은 자리의 값을 읽는다. imageContent를 보고 답했으면, 이미지에서 읽은 내용이니 원문도 확인하라고 덧붙인다.");
        }
        if (image.getUnreadCount() > 0) {
            notices.add("읽지 못한 이미지가 " + image.getUnreadCount() + "개 있다. 물어본 내용이 없으면 원문을 확인하라고 안내한다.");
        }
        return notices;
    }

    /** @param attachment 첨부파일을 읽지 못했으면 null */
    private List<String> describeAttachment(AnnouncementAttachmentContent attachment) {
        if (attachment == null) {
            return List.of("지금은 첨부파일을 읽을 수 없다. 물어본 내용이 본문에 없으면 원문을 확인하라고 안내한다.");
        }
        List<String> notices = new ArrayList<>();
        if (attachment.getFetchedAt().isBefore(LocalDateTime.now().minus(AnnouncementContentReader.EXPIRY))) {
            notices.add("첨부파일은 " + formatDate(attachment.getFetchedAt().toLocalDate())
                    + "에 읽은 내용이다. 그 뒤에 바뀌었을 수 있으니 원문을 확인하라고 안내한다.");
        }
        if (!attachment.getContent().isEmpty()) {
            notices.add("attachmentContent는 첨부파일의 글자다. 표는 한 줄이 한 행이고 '|'로 칸을 나눴으니, 첫 행의 제목과 "
                    + "같은 자리의 값을 읽는다. 대상이나 캠퍼스마다 값이 다르면 나누어 답한다.");
        }
        if (!attachment.getUnreadFileNames().isEmpty()) {
            notices.add("읽지 못한 첨부파일: " + String.join(", ", attachment.getUnreadFileNames())
                    + ". 물어본 내용이 여기에 있을 것 같으면 원문에서 이 파일을 확인하라고 안내한다.");
        }
        return notices;
    }

    private static List<String> describeMismatches(String text, Announcement announcement) {
        List<String> mismatches = StringUtils.hasText(text)
                ? AnnouncementWeekday.findMismatches(text, announcement.getAnnouncementDate()) : List.of();
        return mismatches.isEmpty() ? List.of()
                : List.of("공지에 날짜와 요일이 맞지 않는 곳이 있다: " + String.join(", ", mismatches)
                + ". 이 날짜를 말할 때는 적힌 대로 전하고, 공지의 날짜와 요일이 서로 맞지 않으니 문의처에 확인하라고 알린다.");
    }

    /** AI가 "6분의 5"를 1보다 큰 값으로 잘못 읽는 일이 있어 비율 바로 옆에 계산한 값을 붙인다. */
    private static String addPercents(String content) {
        return content == null ? null : FRACTION.matcher(content).replaceAll(match -> {
            int whole = Integer.parseInt(match.group(1));
            int part = Integer.parseInt(match.group(2));
            return whole > part ? match.group() + "(약 " + Math.round(100.0 * part / whole) + "%)" : match.group();
        });
    }

    /** 연말에 "1월 1일"을 올해 날짜로 넣는 일이 있어, 1년 뒤가 조회할 수 있는 날이면 그 날짜로 본다. */
    static LocalDate correctYear(LocalDate date, LocalDate today) {
        LocalDate nextYear = date.plusYears(1);
        return !nextYear.isBefore(today) && nextYear.isBefore(today.plusDays(MEAL_DAYS)) ? nextYear : date;
    }

    private Object query(ToolContext context, String status, Query query) {
        return run(context, status, session -> transaction.execute(ignored -> query.run(session)));
    }

    /** 내부 오류 내용이 AI를 거쳐 답변에 나오지 않도록 정해진 문구만 돌려준다. */
    static Object run(ToolContext context, String status, Query query) {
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

    static List<Campus> resolveCampuses(Campus requested, ChatToolSession session) {
        Campus campus = requested == null ? session.campus() : requested;
        if (campus == Campus.ALL) {
            return Arrays.stream(Campus.values())
                    .filter(value -> value != Campus.ALL)
                    .toList();
        }
        return List.of(campus);
    }

    /** 여러 날을 물었을 때 조회할 수 없는 날을 메뉴가 없는 날처럼 답하지 않게 한다. */
    private String describeMealRange(LocalDate start, LocalDate end, LocalDate lastDate) {
        if (end.isBefore(lastDate) || start.equals(end)) {
            return null;
        }
        return "식단은 " + formatDate(lastDate) + "까지만 조회된다. 학생이 물은 기간에 그 뒤의 날이 있으면 "
                + "그 날짜는 확인하지 못했다고 답변에 적는다.";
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
        return new ShuttleRoute(shuttle.getShuttleType(), ShuttleOperationFinder.nameOf(shuttle.getShuttleType()),
                shuttle.getOrigin() + " → " + shuttle.getDestination(),
                formatDays(shuttle.getOperatingDays()), findNextDeparture(shuttle), shuttle.getNote(), buses);
    }

    private LocalDateTime findNextDeparture(Shuttle shuttle) {
        return shuttle.getShuttleBuses().isEmpty() || shuttle.getOperatingDays().isEmpty()
                ? null : shuttle.getNextDepartureDateTime();
    }

    private String toTimetable(ShuttleBus bus) {
        List<ShuttleTime> times = bus.getShuttleTimes()
                .stream()
                .sorted(Comparator.comparing(ShuttleTime::getArrivalTime, Comparator.<LocalTime>naturalOrder())
                        .thenComparing(ShuttleTime::getSequence))
                .toList();
        // 중간 정류장의 도착 시각을 종점 도착 시각과 헷갈리지 않도록 정류장마다 출발과 도착을 적는다.
        return bus.getBusName() + ": " + IntStream.range(0, times.size())
                .mapToObj(i -> times.get(i).getArrivalStop() + " " + times.get(i).getArrivalTime().format(TIME_FORMAT)
                        + (i == 0 ? " 출발" : " 도착"))
                .collect(Collectors.joining(" → "));
    }

    /** "졸업 유예"를 학위수여식으로 답하지 않도록, 바꾼 말은 나머지 단어까지 모두 맞는 일정에만 쓴다. */
    private Object searchByKeyword(String asked) {
        String keyword = Arrays.stream(asked.split("\\s+"))
                .map(word -> SCHEDULE_WORDS.getOrDefault(word, word))
                .collect(Collectors.joining(" "));
        if (keyword.equals(asked)) {
            return searchByScheduleWord(asked);
        }
        List<String> words = Arrays.stream(keyword.split("\\s+"))
                .filter(word -> !IGNORED_SCHEDULE_WORDS.contains(word))
                .toList();
        ScheduleSearchResponse found = scheduleService.searchSchedules(words.get(0), LocalDate.now(clock));
        List<ScheduleDto> upcoming = filterByWords(found.upcoming(), words);
        List<ScheduleDto> past = filterByWords(found.past(), words);
        if (upcoming.isEmpty() && past.isEmpty()) {
            return searchByScheduleWord(asked);
        }
        return toScheduleSearch("학사일정에는 '" + asked + "' 대신 '" + String.join(" ", words)
                + "'(으)로 적혀 있어 이 말로 찾았다. 이 일정으로 답한다.", upcoming, past);
    }

    private List<ScheduleDto> filterByWords(List<ScheduleDto> schedules, List<String> words) {
        return schedules.stream()
                .filter(schedule -> words.stream().allMatch(schedule.contents()::contains))
                .toList();
    }

    /** "수강신청 기간"처럼 일정 이름과 띄어쓰기나 표현이 다르면 단어로 나눠 다시 찾는다. */
    private Object searchByScheduleWord(String keyword) {
        LocalDate today = LocalDate.now(clock);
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

    interface Query {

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
                              String attachmentContent, String imageContent, String ifNotFound) {
    }

    record AttachmentDetail(String title, String postedDate, String notice, String attachmentContent,
                            String ifNotFound) {
    }

    record ImageDetail(String title, String postedDate, String notice, String imageContent, String ifNotFound) {
    }

    record Notice(String notice) {
    }

    record Meals(String notice, List<CafeteriaMeals> cafeterias) {
    }

    record CafeteriaMeals(String campus, String cafeteria, List<DayMeals> days) {
    }

    record DayMeals(String date, String notice, List<MealItem> meals) {
    }

    record MealItem(String meal, String hours, String menu) {
    }

    record Shuttles(String notice, List<ShuttleOperation> operations, List<ShuttleTimetable> routes) {
    }

    record ShuttleOperation(String bus, String status, List<OperationNotice> notices) {
    }

    record ShuttleTimetable(String bus, String route, String days, String nextDeparture, String note,
                            List<String> timetable) {
    }

    private record ShuttleRoute(ShuttleType type, String bus, String route, String days, LocalDateTime nextDeparture,
                                String note, List<String> timetable) {

        /** 시간표로 계산한 다음 출발 시각은 방학을 모르므로, 운행하지 않는 날이면 뺀다. */
        ShuttleTimetable during(Operation operation) {
            boolean canDepart = nextDeparture != null && operation.canDepart(nextDeparture.toLocalDate());
            return new ShuttleTimetable(bus, route, days, canDepart
                    ? formatDate(nextDeparture.toLocalDate()) + " " + nextDeparture.format(TIME_FORMAT) : null,
                    note, timetable);
        }
    }

    record ScheduleSearch(String notice, List<ScheduleItem> upcoming, List<ScheduleItem> past) {
    }

    record ScheduleItem(String name, String start, String end) {
    }
}
