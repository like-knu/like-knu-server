package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.config.ChatConfiguration;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementAttachmentContent;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.DepartmentRepository;
import com.woopaca.likeknu.repository.MenuRepository;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.service.CampusPlaceService;
import com.woopaca.likeknu.service.MenuService;
import com.woopaca.likeknu.service.ScheduleService;
import com.woopaca.likeknu.service.WebsiteService;
import com.woopaca.likeknu.service.chat.ChatEvalCase.Turn;
import com.woopaca.likeknu.service.chat.ChatEvalData.Notice;
import com.woopaca.likeknu.service.chat.ChatTurn.AskedAnnouncement;
import com.woopaca.likeknu.service.chat.ChatTurn.Exchange;
import com.woopaca.univclub.club.domain.Club;
import com.woopaca.univclub.club.repository.ClubRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.model.anthropic.autoconfigure.AnthropicChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 고정한 공지와 날짜로 실제 AI에 물어 답변을 채점한다. 비용이 들어 test에서는 빼고 {@code ./gradlew :like-knu-api:chatEval}로 돌린다.
 */
@org.junit.jupiter.api.Tag("chatEval")
@DataJpaTest(properties = "spring.ai.model.chat=anthropic")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ImportAutoConfiguration({AnthropicChatAutoConfiguration.class, ToolCallingAutoConfiguration.class})
@Import({ChatConfiguration.class, ChatTools.class, ChatCampusTools.class, CampusPlaceFinder.class, MenuService.class,
        ScheduleService.class, AnnouncementFinder.class, ShuttleOperationFinder.class})
class ChatEvalTest {

    private static final int CONCURRENCY = 10;
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(60);
    private static final Path REPORT = Path.of("build/reports/chat-eval/report.md");

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        Clock clock() throws IOException {
            return Clock.fixed(ChatEvalData.load().now().toInstant(), ZoneId.of("Asia/Seoul"));
        }
    }

    /** 로컬 설정에는 실제 DB 주소도 있으므로 파일을 통째로 불러오지 않고 API 키만 꺼낸다. */
    @DynamicPropertySource
    static void setApiKey(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.anthropic.api-key", () -> {
            String key = System.getenv("ANTHROPIC_API_KEY");
            try {
                return key != null ? key : PropertiesLoaderUtils.loadProperties(
                        new ClassPathResource("secrets/application-local.properties")).getProperty("spring.ai.anthropic.api-key");
            } catch (IOException exception) {
                throw new IllegalStateException("ANTHROPIC_API_KEY를 넣거나 secrets 서브모듈을 받아야 한다.", exception);
            }
        });
    }

    /** MySQL 전용 SET 컬럼 때문에 H2에는 셔틀 테이블이 없다. */
    @MockitoBean
    private ShuttleRepository shuttleRepository;
    @MockitoBean
    private AnnouncementContentReader contentReader;
    @MockitoBean
    private AnnouncementAttachmentReader attachmentReader;
    @MockitoBean
    private AnnouncementImageReader imageReader;
    @MockitoBean
    private CampusPlaceService placeService;
    @MockitoBean
    private WebsiteService websiteService;
    @MockitoBean
    private ClubRepository clubRepository;
    @Autowired
    private ChatAssistant assistant;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private DepartmentRepository departmentRepository;
    @Autowired
    private AcademicCalendarRepository calendarRepository;
    @Autowired
    private CafeteriaRepository cafeteriaRepository;
    @Autowired
    private MenuRepository menuRepository;

    private final Map<String, Announcement> announcements = new HashMap<>();
    private final Map<String, Department> departments = new HashMap<>();

    private record Answer(ChatEvalCase item, Turn turn, String content, List<String> failures, List<String> softFailures,
                          BigDecimal cost) {
    }

    @DisplayName("고정한 질문에 챗봇이 맞게 답한다")
    @Test
    void should_answerCorrectly() throws Exception {
        save(ChatEvalData.load());
        int runs = Integer.getInteger("chatEval.runs", 3);
        String only = System.getProperty("chatEval.only", "");
        List<ChatEvalCase> cases = ChatEvalCase.load().stream().filter(item -> item.name().contains(only)).toList();
        assertThat(cases).as("'%s'이(가) 들어간 질문", only).isNotEmpty();

        List<Answer> answers = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY);
        try {
            List<Future<List<Answer>>> futures = IntStream.range(0, runs).boxed()
                    .flatMap(run -> cases.stream())
                    .map(item -> executor.submit(() -> ask(item)))
                    .toList();
            for (Future<List<Answer>> future : futures) {
                answers.addAll(future.get());
            }
        } finally {
            executor.shutdownNow();
        }

        String report = describe(cases, answers, runs);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, report);
        System.out.println(report.substring(0, report.indexOf("\n## 틀린 답변")));
        System.out.println("자세한 결과: " + REPORT.toAbsolutePath());
        assertThat(answers).filteredOn(answer -> !answer.failures().isEmpty())
                .extracting(answer -> answer.item().name() + " / " + answer.turn().question() + " → " + answer.failures())
                .isEmpty();
    }

    private List<Answer> ask(ChatEvalCase item) {
        List<Exchange> history = new ArrayList<>();
        List<Answer> answers = new ArrayList<>();
        for (Turn turn : item.turns()) {
            if (turn.answer() != null) {
                history.add(new Exchange(turn.question(), findAsked(turn), turn.answer()));
                continue;
            }
            Answer answer = ask(item, turn, List.copyOf(history));
            answers.add(answer);
            history.add(new Exchange(turn.question(), findAsked(turn), answer.content()));
        }
        return answers;
    }

    private AskedAnnouncement findAsked(Turn turn) {
        Announcement announcement = announcements.get(turn.notice());
        return announcement == null ? null : AskedAnnouncement.of(announcement);
    }

    private Answer ask(ChatEvalCase item, Turn asked, List<Exchange> history) {
        AskedAnnouncement announcement = findAsked(asked);
        Long departmentId = item.department() == null ? null : departments.get(item.department()).getId();
        ChatTurn turn = new ChatTurn("평가", 1L, item.campus(), departmentId, asked.question(),
                announcement, history);
        ChatUsageMeter meter = new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5);
        ChatAnswer answer = new ChatAnswer(turn, meter);
        ChatToolSession session = new ChatToolSession(turn.campus(), departmentId, turn.question(), answer);
        if (announcement != null) {
            session.askAbout(announcement.id());
        }
        try {
            assistant.answer(turn, session, meter).doOnNext(answer::append).blockLast(ANSWER_TIMEOUT);
        } catch (RuntimeException exception) {
            return new Answer(item, asked, "", List.of("답변 실패: " + exception.getMessage()), List.of(),
                    answer.close(ChatMessageStatus.FAILED).usage().cost());
        }
        ChatAnswer.Result result = answer.close(ChatMessageStatus.COMPLETED);
        return new Answer(item, asked, result.content(), asked.findFailures(result.content()),
                asked.findSoftFailures(result.content()), result.usage().cost());
    }

    private static String describe(List<ChatEvalCase> cases, List<Answer> answers, int runs) {
        long passed = answers.stream().filter(answer -> answer.failures().isEmpty()).count();
        BigDecimal cost = answers.stream().map(Answer::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
        StringBuilder report = new StringBuilder("# 챗봇 답변 평가\n\n%d개 답변 중 %d개 통과, 비용 $%.3f\n\n"
                .formatted(answers.size(), passed, cost));
        report.append("| 질문 | 통과 | 평균 길이 | 놓친 기준 |\n|---|---|---|---|\n");
        for (ChatEvalCase item : cases) {
            for (Turn turn : item.turns()) {
                List<Answer> asked = answers.stream()
                        .filter(answer -> answer.item() == item && answer.turn() == turn)
                        .toList();
                if (asked.isEmpty()) {
                    continue;
                }
                Map<String, Integer> missed = new TreeMap<>();
                asked.forEach(answer -> {
                    answer.failures().forEach(failure -> missed.merge(failure, 1, Integer::sum));
                    answer.softFailures().forEach(failure -> missed.merge("(참고) " + failure, 1, Integer::sum));
                });
                report.append("| %s / %s | %d/%d | %.0f자 | %s |\n".formatted(item.name(), turn.question(),
                        asked.stream().filter(answer -> answer.failures().isEmpty()).count(), runs,
                        asked.stream().mapToInt(answer -> answer.content().length()).average().orElse(0),
                        String.join(", ", missed.entrySet().stream()
                                .map(entry -> entry.getKey() + " " + entry.getValue() + "번").toList())));
            }
        }
        report.append("\n## 틀린 답변\n");
        answers.stream().filter(answer -> !answer.failures().isEmpty()).forEach(answer -> append(report, answer));
        report.append("\n## 통과한 답변\n");
        answers.stream().filter(answer -> answer.failures().isEmpty()).forEach(answer -> append(report, answer));
        return report.toString();
    }

    private static void append(StringBuilder report, Answer answer) {
        report.append("\n### %s / %s\n".formatted(answer.item().name(), answer.turn().question()));
        if (!answer.failures().isEmpty()) {
            report.append("\n%s\n이유: %s\n".formatted(String.join(", ", answer.failures()), answer.item().reason()));
        }
        report.append("\n").append(answer.content()).append("\n");
    }

    private void save(ChatEvalData data) {
        data.departments().forEach(item -> departments.put(item.name(), departmentRepository.save(Department.builder()
                .name(item.name()).college(item.college()).homepageUrl("https://example.com")
                .boardUrl("https://example.com/board").collecting(true).build())));
        Map<String, Notice> notices = new HashMap<>();
        data.announcements().forEach(item -> {
            notices.put(item.title(), item);
            announcements.put(item.title(), announcementRepository.save(Announcement.builder()
                    .announcementTitle(item.title()).announcementDate(item.date())
                    .announcementUrl("https://example.com/" + announcements.size())
                    .campus(item.campus()).category(item.category()).tag(item.tag())
                    .department(departments.get(item.department())).build()));
        });
        data.schedules().forEach(item -> calendarRepository.save(AcademicCalendar.builder()
                .contents(item.contents()).startDate(item.start()).endDate(item.end()).build()));
        data.cafeterias().forEach(item -> {
            Cafeteria unsaved = Cafeteria.builder()
                    .cafeteriaName(item.name()).campus(item.campus()).sequence(item.sequence())
                    .weekdayBreakfast(item.weekday().get(0)).weekdayLunch(item.weekday().get(1))
                    .weekdayDinner(item.weekday().get(2)).weekendBreakfast(item.weekend().get(0))
                    .weekendLunch(item.weekend().get(1)).weekendDinner(item.weekend().get(2)).build();
            // 식당 ID는 자동으로 만들어지지 않는다.
            ReflectionTestUtils.setField(unsaved, "id", "cafeteria_" + item.campus() + item.sequence());
            Cafeteria cafeteria = cafeteriaRepository.save(unsaved);
            item.menus().forEach(menu -> menuRepository.save(Menu.builder()
                    .cafeteria(cafeteria).menuDate(menu.date()).mealType(menu.meal()).menus(menu.menus()).build()));
        });

        when(contentReader.read(any())).thenAnswer(call -> Optional.of(toContent(notices, call.getArgument(0))));
        when(contentReader.read(any(), any())).thenAnswer(call -> Optional.of(toContent(notices, call.getArgument(0))));
        when(attachmentReader.read(any())).thenAnswer(call -> toAttachment(notices, call.getArgument(0)));
        when(imageReader.read(any(), any(), any())).thenReturn(Optional.empty());
        when(shuttleRepository.findByCampusesContains(any())).thenAnswer(call -> List.of(
                toShuttle(ShuttleType.CIRCULAR_BUS), toShuttle(ShuttleType.SCHOOL_BUS)));
        when(placeService.getActivePlaces()).thenReturn(data.places());
        when(websiteService.getActiveWebsites()).thenReturn(data.websites());
        List<Club> clubs = data.clubs().stream()
                .map(item -> Club.builder().name(item.name()).campus(item.campus()).category(item.category())
                        .tag(item.tag()).introduction(item.introduction()).build())
                .toList();
        IntStream.range(0, clubs.size()).forEach(index -> clubs.get(index).withGeneratedId(index + 1L));
        when(clubRepository.findAll()).thenReturn(clubs);
    }

    private static AnnouncementContent toContent(Map<String, Notice> notices, Announcement announcement) {
        Notice notice = notices.get(announcement.getAnnouncementTitle());
        return AnnouncementContent.builder().announcementId(announcement.getId()).title(notice.title())
                .content(notice.content()).hasImage(notice.hasImage()).attachments(notice.attachmentNames())
                .fetchedAt(LocalDateTime.now()).build();
    }

    private static Optional<AnnouncementAttachmentContent> toAttachment(Map<String, Notice> notices,
                                                                        Announcement announcement) {
        Notice notice = notices.get(announcement.getAnnouncementTitle());
        return Optional.ofNullable(notice.attachment()).map(text -> AnnouncementAttachmentContent.builder()
                .announcementId(announcement.getId()).title(notice.title()).content(text)
                .unreadNames(notice.unreadNames()).fetchedAt(LocalDateTime.now()).build());
    }

    private static Shuttle toShuttle(ShuttleType type) {
        Shuttle shuttle = Shuttle.builder().origin("천안캠퍼스").destination("공주캠퍼스").shuttleType(type)
                .operatingDays(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)).build();
        // ID가 없으면 두 노선을 같은 것으로 보고 하나만 남긴다.
        ReflectionTestUtils.setField(shuttle, "id", type.name());
        shuttle.getShuttleBuses().add(ShuttleBus.builder().busName("1호차").shuttle(shuttle).shuttleTimes(List.of(
                new ShuttleTime(1, "천안캠퍼스", LocalTime.of(13, 30)),
                new ShuttleTime(2, "공주캠퍼스", LocalTime.of(14, 30)))).build());
        return shuttle;
    }
}
