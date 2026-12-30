package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.config.ClockConfiguration;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementAttachmentContent;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.entity.AnnouncementImageContent;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.entity.Shuttle;
import com.woopaca.likeknu.entity.ShuttleBus;
import com.woopaca.likeknu.entity.ShuttleTime;
import com.woopaca.likeknu.repository.ShuttleRepository;
import com.woopaca.likeknu.service.MenuService;
import com.woopaca.likeknu.service.ScheduleService;
import com.woopaca.likeknu.service.chat.ChatSource.Type;
import com.woopaca.likeknu.service.chat.ChatTools.AnnouncementDetail;
import com.woopaca.likeknu.service.chat.ChatTools.AnnouncementItem;
import com.woopaca.likeknu.service.chat.ChatTools.AnnouncementSearch;
import com.woopaca.likeknu.service.chat.ChatTools.AttachmentDetail;
import com.woopaca.likeknu.service.chat.ChatTools.CafeteriaMeals;
import com.woopaca.likeknu.service.chat.ChatTools.Meals;
import com.woopaca.likeknu.service.chat.ChatTools.ImageDetail;
import com.woopaca.likeknu.service.chat.ChatTools.Notice;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleItem;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleSearch;
import com.woopaca.likeknu.service.chat.ChatTools.Shuttles;
import com.woopaca.likeknu.service.chat.ShuttleOperationFinder.OperationNotice;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import({ChatTools.class, MenuService.class, ScheduleService.class, AnnouncementFinder.class,
        ShuttleOperationFinder.class, ClockConfiguration.class})
class ChatToolsTest {

    /** MySQL 전용 SET 컬럼 때문에 H2에는 셔틀 테이블이 없다. */
    @MockitoBean
    private ShuttleRepository shuttleRepository;
    @MockitoBean
    private AnnouncementContentReader contentReader;
    @MockitoBean
    private AnnouncementAttachmentReader attachmentReader;
    @MockitoBean
    private AnnouncementImageReader imageReader;
    @Autowired
    private ChatTools chatTools;
    @Autowired
    private TestEntityManager entityManager;

    private final LocalDate today = LocalDate.now();
    private final ChatAnswer answer = new ChatAnswer(new ChatTurn("대화", 1L, Campus.CHEONAN, null, "질문", null, List.of()),
            new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5));
    private final ToolContext context = new ToolContext(
            new ChatToolSession(Campus.CHEONAN, null, "질문", answer).toContext());

    @BeforeEach
    void setUp() {
        when(contentReader.read(any(), any())).thenAnswer(invocation -> contentReader.read(invocation.getArgument(0)));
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
        assertThat(sources()).containsExactly(ChatSource.of(Type.MEAL, "천안캠 식단", Campus.CHEONAN));

        assertThat(meals(chatTools.getMeals(Campus.ALL, null, null, context)))
                .extracting(CafeteriaMeals::cafeteria).containsExactly("드림", "학생식당");
        assertThat(meals(chatTools.getMeals(Campus.SINGWAN, today.plusDays(5).toString(), 7, context)))
                .singleElement().satisfies(cafeteria -> assertThat(cafeteria.days()).hasSize(2));
    }

    @DisplayName("여러 날의 식단이 조회할 수 있는 마지막 날에 닿으면 그 뒤는 확인하지 못했다고 알린다")
    @Test
    void should_describeLastMealDate() {
        assertThat(((Meals) chatTools.getMeals(null, today.plusDays(2).toString(), 7, context)).notice())
                .contains(today.plusDays(6).toString(), "확인하지 못했다고");
        assertThat(((Meals) chatTools.getMeals(null, null, 3, context)).notice()).isNull();
        assertThat(((Meals) chatTools.getMeals(null, today.plusDays(6).toString(), 1, context)).notice()).isNull();
    }

    @DisplayName("요일표에 어느 주인지 적는다")
    @Test
    void should_nameWeeks() {
        assertThat(ChatAssistant.listWeekdays(LocalDate.of(2026, 12, 26)))
                .contains("12/27(일) <다음 주> 12/28(월)", "1/3(일) <2주 뒤> 1/4(월)");
        assertThat(ChatAssistant.listWeekdays(LocalDate.of(2026, 12, 28)))
                .startsWith("<이번 주> 2026년 12/28(월) 12/29(화)").contains("1/3(일) <다음 주> 1/4(월)");
    }

    @DisplayName("식단이 없는 날짜와 잘못된 날짜는 이유를 알려 준다")
    @Test
    void should_explain_when_mealDateIsInvalid() {
        assertThat(chatTools.getMeals(null, today.plusDays(7).toString(), null, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.toString())
                        .contains(ChatTools.formatDate(today.plusDays(7)) + "이다", ChatTools.formatDate(today.plusDays(6)) + "까지"));
        assertThat(chatTools.getMeals(null, today.minusDays(1).toString(), null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.getMeals(null, "내일", null, context)).isInstanceOf(Notice.class);
        assertThat(sources()).isEmpty();
    }

    @DisplayName("연말에 다음 해의 날짜를 올해로 넣어도 바로잡고, 요일표에 연도를 적는다")
    @Test
    void should_useNextYear_atYearEnd() {
        LocalDate yearEnd = LocalDate.of(2026, 12, 26);
        assertThat(ChatTools.correctYear(LocalDate.of(2026, 1, 1), yearEnd)).isEqualTo("2027-01-01");
        assertThat(ChatTools.correctYear(LocalDate.of(2026, 1, 2), yearEnd)).isEqualTo("2026-01-02");
        assertThat(ChatTools.correctYear(LocalDate.of(2026, 12, 28), yearEnd)).isEqualTo("2026-12-28");
        assertThat(ChatAssistant.listWeekdays(yearEnd))
                .startsWith("<이번 주> 2026년 12/26(토) 12/27(일)").contains("12/31(목) 2027년 1/1(금) 1/2(토)");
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
        assertThat(chatTools.searchSchedules("축제", null, context)).isInstanceOfSatisfying(Notice.class,
                notice -> assertThat(notice.notice()).contains("search_announcements"));
        assertThat(chatTools.searchSchedules(null, today.plusDays(1).toString().substring(0, 7), context))
                .asInstanceOf(InstanceOfAssertFactories.list(ScheduleItem.class))
                .extracting(ScheduleItem::name).contains("1학기 수강신청기간");
    }

    @DisplayName("학생이 쓰는 말이 학사일정과 달라도 찾고, 어떤 말로 찾았는지 알린다")
    @Test
    void should_findSchedules_byStudentWords() {
        entityManager.persist(AcademicCalendar.builder().contents("1학기 등록")
                .startDate(today.plusDays(10)).endDate(today.plusDays(12)).build());
        entityManager.persist(AcademicCalendar.builder().contents("전기 학위수여식")
                .startDate(today.plusDays(5)).endDate(today.plusDays(5)).build());

        for (String keyword : List.of("등록금", "등록금 납부", "1학기 등록금")) {
            assertThat(chatTools.searchSchedules(keyword, null, context))
                    .isInstanceOfSatisfying(ScheduleSearch.class, found -> {
                        assertThat(found.upcoming()).extracting(ScheduleItem::name).containsExactly("1학기 등록");
                        assertThat(found.notice()).contains(keyword, "등록");
                    });
        }
        assertThat(chatTools.searchSchedules("졸업식", null, context)).isInstanceOfSatisfying(ScheduleSearch.class,
                found -> assertThat(found.upcoming()).extracting(ScheduleItem::name).containsExactly("전기 학위수여식"));
        assertThat(chatTools.searchSchedules("졸업식 날짜", null, context)).isInstanceOf(ScheduleSearch.class);
        for (String keyword : List.of("졸업 유예", "등록금 반환")) {
            assertThat(chatTools.searchSchedules(keyword, null, context)).isInstanceOf(Notice.class);
        }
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

    @DisplayName("띄어쓰기와 말이 달라도 공지를 찾고, 다른 캠퍼스와 다른 학과의 공지는 뺀다")
    @Test
    void should_searchAnnouncements() {
        Department other = saveDepartment("사학과", true, LocalDateTime.now());
        saveAnnouncement("2027학년도 1학기 국가장학금 1차 신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        saveAnnouncement("천안캠퍼스 학생생활관 입실신청 안내", Category.DORMITORY, Campus.CHEONAN, null, 2);
        saveAnnouncement("예산캠퍼스 학생생활관 입실신청 안내", Category.DORMITORY, Campus.YESAN, null, 1);
        saveAnnouncement("사학과 국가 장학금 신청", Category.DEPARTMENT, Campus.ALL, other, 0);

        assertThat(titles(chatTools.searchAnnouncements("국가 장학금 신청", null, null, null, null, context)))
                .containsExactly("2027학년도 1학기 국가장학금 1차 신청 안내");
        assertThat(titles(chatTools.searchAnnouncements("기숙사 입사", null, null, null, null, context)))
                .containsExactly("천안캠퍼스 학생생활관 입실신청 안내");
        assertThat(titles(chatTools.searchAnnouncements(null, Category.DORMITORY, null, Campus.ALL, null, context)))
                .containsExactly("예산캠퍼스 학생생활관 입실신청 안내", "천안캠퍼스 학생생활관 입실신청 안내");
        assertThat(titles(chatTools.searchAnnouncements("장학금", null, "사학", null, null, context)))
                .containsExactly("사학과 국가 장학금 신청");
        assertThat(chatTools.searchAnnouncements("축제", null, null, null, null, context)).isInstanceOf(Notice.class);
    }

    @DisplayName("다른 지역의 축제 소식이 많아도 대동제 공지를 찾는다")
    @Test
    void should_findUniversityFestival() {
        for (int i = 0; i < 10; i++) {
            saveAnnouncement("지역 축제 소식 " + i, Category.STUDENT_NEWS, Campus.ALL, null, i);
        }
        saveAnnouncement("2026학년도 대동제 행사 안내", Category.STUDENT_NEWS, Campus.ALL, null, 90);

        assertThat(titles(chatTools.searchAnnouncements("축제", null, null, null, null, context)))
                .contains("2026학년도 대동제 행사 안내", "지역 축제 소식 0");
    }

    @DisplayName("학교 축제가 아닌 축제를 물으면 대동제를 섞지 않고, 정확히 맞는 공지로 보낸다")
    @Test
    void should_notMixUniversityFestival() {
        saveAnnouncement("2026학년도 대동제 행사 안내", Category.STUDENT_NEWS, Campus.ALL, null, 90);
        saveAnnouncement("학생생활관 가을 축제 안내", Category.DORMITORY, Campus.ALL, null, 10);

        for (String keyword : List.of("생활관 축제", "학교 축제 일정", "대학축제")) {
            assertThat(chatTools.searchAnnouncements(keyword, null, null, null, null, context))
                    .isInstanceOfSatisfying(AnnouncementSearch.class, found -> assertThat(found.notice()).isNull());
        }
        assertThat(titles(chatTools.searchAnnouncements("생활관 축제", null, null, null, null, context)))
                .containsExactly("학생생활관 가을 축제 안내");
        for (String keyword : List.of("학교 축제", "가을 축제")) {
            assertThat(titles(chatTools.searchAnnouncements(keyword, null, null, null, null, context)))
                    .containsExactlyInAnyOrder("학생생활관 가을 축제 안내", "2026학년도 대동제 행사 안내");
        }
    }

    @DisplayName("신청으로 찾아 지난 공지만 나오면 제목에 신청이 없는 최근 공지도 함께 보낸다")
    @Test
    void should_findRecent_when_onlyOldHasCommonWord() {
        saveAnnouncement("교직이수 신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 200);
        saveAnnouncement("교직과정 이수예정자 선발", Category.STUDENT_NEWS, Campus.ALL, null, 2);

        assertThat(titles(chatTools.searchAnnouncements("교직 신청", null, null, null, null, context)))
                .containsExactly("교직과정 이수예정자 선발", "교직이수 신청 안내");

        saveAnnouncement("교직 추가 신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        assertThat(titles(chatTools.searchAnnouncements("교직 신청", null, null, null, null, context)))
                .containsExactly("교직 추가 신청 안내", "교직이수 신청 안내");
    }

    @DisplayName("일부 단어만 맞으면 드문 단어와 맞는 공지를 먼저 보내고 일부만 맞았다고 알린다")
    @Test
    void should_searchPartially() {
        for (int i = 0; i < 10; i++) {
            saveAnnouncement("모집 신청 " + i, Category.STUDENT_NEWS, Campus.ALL, null, i);
        }
        saveAnnouncement("교환학생 선발", Category.STUDENT_NEWS, Campus.ALL, null, 100);

        assertThat(chatTools.searchAnnouncements("교환학생 신청", null, null, null, null, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> {
                    assertThat(found.notice()).contains("일부 단어");
                    assertThat(found.announcements()).hasSize(8).first()
                            .extracting(AnnouncementItem::title).isEqualTo("교환학생 선발");
                });
    }

    @DisplayName("여러 번 검색해도 답변에서 말한 공지를 출처로 남기고, 말하지 않은 공지는 남기지 않는다")
    @Test
    void should_keepMentionedSource_afterAnotherSearch() {
        saveAnnouncement("2027학년도 교직과정 이수예정자 선발(컴퓨터공학과)", Category.STUDENT_NEWS, Campus.ALL, null, 2);
        saveAnnouncement("안내 - 경영학과 챗봇 구미 사용법", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        chatTools.searchAnnouncements("교직과정", null, null, null, null, context);
        chatTools.searchAnnouncements("경영학과", null, null, null, null, context);
        reply("경영학과 교직과정 공지는 찾지 못했어요.\n- 2027학년도 교직과정 이수예정자 선발(컴퓨터공학과) (2026-12-24 게시)");

        assertThat(sources()).extracting(ChatSource::title)
                .containsExactly("2027학년도 교직과정 이수예정자 선발(컴퓨터공학과)");
    }

    @DisplayName("재학생으로 물어도 제목에 재적생으로 적힌 최신 공지를 먼저 찾는다")
    @Test
    void should_findEnrolledStudentAnnouncements() {
        saveAnnouncement("2025학년도 천안캠퍼스 학생생활관 재학생 입실신청 안내", Category.DORMITORY, Campus.ALL, null, 700);
        saveAnnouncement("2027학년도 천안캠퍼스 학생생활관 재적생 입실신청 안내문", Category.DORMITORY, Campus.ALL, null, 20);
        saveAnnouncement("2027학년도 천안캠퍼스 학생생활관 신입생 입실신청 안내문", Category.DORMITORY, Campus.ALL, null, 10);

        for (String keyword : List.of("재학생 기숙사", "재적생 생활관 입실신청")) {
            assertThat(titles(chatTools.searchAnnouncements(keyword, null, null, null, null, context)))
                    .containsExactly("2027학년도 천안캠퍼스 학생생활관 재적생 입실신청 안내문",
                            "2025학년도 천안캠퍼스 학생생활관 재학생 입실신청 안내");
        }
    }

    @DisplayName("생활관의 대상별 공지가 없으면 모든 대상의 선발 일정 공지를 함께 돌려준다")
    @Test
    void should_includeDormitorySchedule_when_applicantAnnouncementIsMissing() {
        String schedule = "2027학년도 학생생활관 입실대상자별 선발 일정 사전 안내";
        String regular = "2026학년도 학생생활관 신입생(정시) 입실신청 안내문";
        String early = "2027학년도 학생생활관 신입생(수시합격자) 입실신청 안내문";
        saveAnnouncement(regular, Category.DORMITORY, Campus.ALL, null, 330);
        saveAnnouncement(early, Category.DORMITORY, Campus.ALL, null, 5);
        assertThat(titles(chatTools.searchAnnouncements("기숙사 정시", null, null, null, null, context)))
                .containsExactly(regular);
        saveAnnouncement(schedule, Category.STUDENT_NEWS, Campus.ALL, null, 30);

        assertThat(titles(chatTools.searchAnnouncements("기숙사 정시", null, null, null, null, context)))
                .containsExactly(schedule, regular);
        assertThat(titles(chatTools.searchAnnouncements("편입", Category.DORMITORY, null, null, null, context)))
                .containsExactly(schedule);
        assertThat(titles(chatTools.searchAnnouncements("기숙사 수시", null, null, null, null, context)))
                .containsExactly(early);
        assertThat(titles(chatTools.searchAnnouncements("정시", null, null, null, null, context)))
                .containsExactly(regular);
    }

    @DisplayName("공지를 찾지 못했다고 답하면 검색에서 나온 공지를 출처로 남기지 않는다")
    @Test
    void should_haveNoSource_when_answerMentionsNothing() {
        saveAnnouncement("2027학년도 천안캠퍼스 학생생활관 재적생 입실신청 안내문", Category.DORMITORY, Campus.ALL, null, 1);
        saveAnnouncement("2027학년도 천안캠퍼스 학생생활관 생활지도사 모집 안내", Category.DORMITORY, Campus.ALL, null, 2);
        chatTools.searchAnnouncements("생활관", null, null, null, null, context);
        reply("천안캠퍼스 생활관 축제에 대한 공지는 찾지 못했어요. 생활관 게시판을 확인해 보세요.");

        assertThat(sources()).isEmpty();
    }

    @DisplayName("수집하지 않는 학과는 공지가 없다고 하지 않고 홈페이지로 안내한다")
    @Test
    void should_explain_when_departmentIsNotCollected() {
        saveDepartment("간호학과", false, null);
        saveDepartment("기계공학부", true, null);
        saveDepartment("기계설계학과", true, LocalDateTime.now());

        assertThat(chatTools.searchAnnouncements("장학", null, "간호학과", null, null, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.notice()).contains("홈페이지"));
        assertThat(chatTools.searchAnnouncements("장학", null, "기계공학부", null, null, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.notice()).contains("홈페이지"));
        assertThat(chatTools.searchAnnouncements("장학", null, "기계과", null, null, context))
                .isInstanceOfSatisfying(Notice.class,
                        notice -> assertThat(notice.notice()).contains("기계공학부, 기계설계학과"));
        assertThat(chatTools.searchAnnouncements("장학", null, "마법학과", null, null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.searchAnnouncements("장학", Category.DEPARTMENT, null, null, null, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.notice()).contains("학과를 고르"));
        assertThat(sources()).extracting(ChatSource::type)
                .containsExactly(Type.DEPARTMENT_HOMEPAGE, Type.DEPARTMENT_HOMEPAGE, Type.DEPARTMENT_SELECT);
    }

    @DisplayName("AI가 학과 이름을 빠뜨려도 질문에 적힌 학과의 공지를 찾는다")
    @Test
    void should_searchDepartment_when_questionMentionsIt() {
        Department tourism = saveDepartment("관광경영학과", true, LocalDateTime.now());
        Department business = saveDepartment("경영학과", true, LocalDateTime.now());
        saveAnnouncement("교직과정 이수예정자 선발", Category.DEPARTMENT, Campus.ALL, tourism, 1);
        saveAnnouncement("교직과정 경영학과 선발", Category.DEPARTMENT, Campus.ALL, business, 2);
        saveAnnouncement("교직이수 신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 200);
        ToolContext asked = new ToolContext(new ChatToolSession(Campus.CHEONAN, null,
                "관광경영학과 교직과정 신청 기간 알려줘", answer).toContext());

        assertThat(titles(chatTools.searchAnnouncements("교직", null, null, null, null, asked)))
                .containsExactly("교직과정 이수예정자 선발", "교직이수 신청 안내");
        assertThat(titles(chatTools.searchAnnouncements("교직", Category.STUDENT_NEWS, null, null, null, asked)))
                .contains("교직과정 이수예정자 선발");
        assertThat(titles(chatTools.searchAnnouncements("교직", Category.DEPARTMENT, null, null, null, asked)))
                .containsExactly("교직과정 이수예정자 선발");
        assertThat(titles(chatTools.searchAnnouncements("교직", null, null, null, null, context)))
                .containsExactly("교직이수 신청 안내");
    }

    @DisplayName("학생이 고른 학과의 공지가 나오면 학생 본인의 학과라고 알린다")
    @Test
    void should_tellOwnDepartment_when_itsAnnouncementIsFound() {
        Department computer = saveDepartment("컴퓨터공학과", true, LocalDateTime.now());
        saveAnnouncement("2027년도 2월 졸업 대상자 서류 제출", Category.DEPARTMENT, Campus.ALL, computer, 5);
        saveAnnouncement("2026학년도 전기 졸업유예 신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 5);
        ToolContext asked = new ToolContext(new ChatToolSession(Campus.CHEONAN, computer.getId(),
                "졸업하려면 뭐 해야 돼?", answer).toContext());

        for (Category category : new Category[]{null, Category.DEPARTMENT}) {
            assertThat(chatTools.searchAnnouncements("졸업", category, null, null, null, asked))
                    .isInstanceOfSatisfying(AnnouncementSearch.class,
                            found -> assertThat(found.notice()).contains("학생이 고른 학과는 컴퓨터공학과다"));
        }
        assertThat(chatTools.searchAnnouncements("졸업유예", null, null, null, null, asked))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> assertThat(found.notice()).isNull());
    }

    @DisplayName("다른 학과를 말해도 학생이 고른 학과의 공지를 함께 찾는다")
    @Test
    void should_searchSelectedDepartment_when_questionMentionsAnother() {
        Department computer = saveDepartment("컴퓨터공학과", true, LocalDateTime.now());
        Department business = saveDepartment("경영학과", true, LocalDateTime.now());
        saveDepartment("간호학과", false, null);
        saveAnnouncement("복수전공 신청", Category.DEPARTMENT, Campus.ALL, computer, 1);
        saveAnnouncement("복수전공 면접", Category.DEPARTMENT, Campus.ALL, business, 2);

        ToolContext asked = new ToolContext(new ChatToolSession(Campus.CHEONAN, computer.getId(),
                "경영학과 복수전공하려는데 우리 과 공지 있어?", answer).toContext());
        for (Category category : new Category[]{null, Category.DEPARTMENT}) {
            assertThat(titles(chatTools.searchAnnouncements("복수전공", category, null, null, null, asked)))
                    .containsExactly("복수전공 신청", "복수전공 면접");
        }
        assertThat(chatTools.searchAnnouncements("복수전공", null, "경영학과", null, null, asked))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> {
                    assertThat(found.notice()).contains("학생이 고른 학과는 컴퓨터공학과다");
                    assertThat(titles(found)).containsExactly("복수전공 신청", "복수전공 면접");
                });
        ToolContext other = new ToolContext(new ChatToolSession(Campus.CHEONAN, computer.getId(),
                "경영학과 복수전공 공지 있어?", answer).toContext());
        assertThat(titles(chatTools.searchAnnouncements("복수전공", null, "경영학과", null, null, other)))
                .containsExactly("복수전공 면접");

        ToolContext uncollected = new ToolContext(new ChatToolSession(Campus.CHEONAN, computer.getId(),
                "간호학과 복수전공하려는데 우리 과 공지 있어?", answer).toContext());
        assertThat(chatTools.searchAnnouncements("복수전공", Category.DEPARTMENT, null, null, null, uncollected))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> {
                    assertThat(found.notice()).contains("간호학과 공지는 앱에 아직 없다", "컴퓨터공학과");
                    assertThat(titles(found)).containsExactly("복수전공 신청");
                });
    }

    @DisplayName("검색한 공지만 번호로 읽고, 읽은 공지만 출처로 남긴다")
    @Test
    void should_readAnnouncement() {
        saveAnnouncement("근로 모집 가", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        Announcement read = saveAnnouncement("근로 모집 나", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOf(Notice.class);

        assertThat(titles(chatTools.searchAnnouncements("근로", null, null, null, null, context))).hasSize(2);
        when(contentReader.read(read)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(read.getId()).title(read.getAnnouncementTitle()).content("신청기간: 12. 28.까지").hasImage(false)
                .attachments(List.of("신청서.hwp")).fetchedAt(LocalDateTime.now()).build()));

        assertThat(chatTools.readAnnouncement(2, context)).isInstanceOfSatisfying(AnnouncementDetail.class, detail -> {
            assertThat(detail.content()).isEqualTo("신청기간: 12. 28.까지");
            assertThat(detail.notice()).contains("첨부파일");
            assertThat(detail.ifNotFound()).contains("다른 공지");
        });
        assertThat(sources()).containsExactly(ChatSource.announcement(read));
    }

    @DisplayName("본문이 짧으면 첨부파일도 함께 읽고, 길면 필요할 때 읽도록 알린다")
    @Test
    void should_readAttachments() {
        Announcement announcement = saveAnnouncement("입실신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        chatTools.searchAnnouncements("입실신청", null, null, null, null, context);
        when(attachmentReader.read(announcement)).thenReturn(Optional.of(AnnouncementAttachmentContent.builder()
                .announcementId(announcement.getId()).title(announcement.getAnnouncementTitle())
                .content("[첨부파일: 안내문.pdf]\n입실신청 | 1. 5.까지").unreadNames(List.of("포스터.png"))
                .fetchedAt(LocalDateTime.now()).build()));

        saveContent(announcement, "붙임 안내문 참조", List.of("안내문.pdf", "포스터.png"));
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class, detail -> {
            assertThat(detail.attachmentContent()).contains("1. 5.까지");
            assertThat(detail.notice()).contains("읽지 못한 첨부파일: 포스터.png").doesNotContain("추측하지");
            assertThat(detail.ifNotFound()).contains("다른 공지");
        });

        saveContent(announcement, "가".repeat(300), List.of("안내문.pdf"));
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class, detail -> {
            assertThat(detail.attachmentContent()).isNull();
            assertThat(detail.ifNotFound()).contains("read_attachments");
        });
        assertThat(chatTools.readAttachments(1, context)).isInstanceOfSatisfying(AttachmentDetail.class,
                detail -> assertThat(detail.attachmentContent()).contains("1. 5.까지"));
        assertThat(chatTools.readAttachments(9, context)).isInstanceOf(Notice.class);
    }

    @DisplayName("첨부파일을 읽지 못하면 추측하지 않도록 알린다")
    @Test
    void should_explain_when_attachmentIsUnreadable() {
        Announcement announcement = saveAnnouncement("입실신청 안내", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        chatTools.searchAnnouncements("입실신청", null, null, null, null, context);
        saveContent(announcement, "", List.of("안내문.pdf"));

        when(attachmentReader.read(announcement)).thenReturn(Optional.empty());
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains("추측하지"));

        saveContent(announcement, "", List.of("합격자 명단.pdf"));
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains("추측하지"));
    }

    private void saveContent(Announcement announcement, String content, List<String> attachments) {
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title(announcement.getAnnouncementTitle()).content(content)
                .attachments(attachments).fetchedAt(LocalDateTime.now()).build()));
    }

    @DisplayName("본문이 이미지뿐이거나 읽지 못하면 추측하지 않도록 알린다")
    @Test
    void should_explain_when_contentIsUnreadable() {
        Announcement announcement = saveAnnouncement("포스터", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        chatTools.searchAnnouncements("포스터", null, null, null, null, context);

        when(contentReader.read(announcement)).thenReturn(Optional.empty());
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOf(Notice.class);
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title(announcement.getAnnouncementTitle()).content("").hasImage(true)
                .attachments(List.of()).fetchedAt(LocalDateTime.now()).build()));
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains("추측하지"));
    }

    @DisplayName("본문이 짧으면 이미지를 함께 읽고, 길면 따로 물을 때만 읽고, 명단일 수 있으면 읽지 않는다")
    @Test
    void should_readImages() {
        Announcement poster = saveAnnouncement("모의토익 안내", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        Announcement winners = saveAnnouncement("모의토익 당첨자 안내", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        chatTools.searchAnnouncements("모의토익", null, null, null, null, context);
        when(imageReader.read(any(), any(), any())).thenReturn(Optional.of(AnnouncementImageContent.builder()
                .announcementId(poster.getId()).title(poster.getAnnouncementTitle()).content("응시료 | 7,000원")
                .unreadCount(1).fetchedAt(LocalDateTime.now()).build()));

        saveImageContent(poster, "");
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class, detail -> {
            assertThat(detail.imageContent()).isEqualTo("응시료 | 7,000원");
            assertThat(detail.notice()).contains("이미지에서 읽은", "읽지 못한 이미지가 1개").doesNotContain("추측하지");
        });

        clearInvocations(imageReader);
        saveImageContent(poster, "가".repeat(300));
        saveImageContent(winners, "");
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains("이미지는 아직 읽지 않았다", "read_images"));
        assertThat(chatTools.readAnnouncement(2, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains("추측하지"));
        assertThat(chatTools.readImages(2, context)).isInstanceOfSatisfying(Notice.class,
                notice -> assertThat(notice.notice()).contains("명단일 수 있어 읽지 않았다", "안내 공지를 찾아"));
        assertThat(chatTools.readImages(9, context)).isInstanceOf(Notice.class);
        verify(imageReader, never()).read(any(), any(), any());

        assertThat(chatTools.readImages(1, context)).isInstanceOfSatisfying(ImageDetail.class, detail -> {
            assertThat(detail.imageContent()).isEqualTo("응시료 | 7,000원");
            assertThat(detail.notice()).contains("이미지에서 읽은", "읽지 못한 이미지가 1개");
        });
    }

    @DisplayName("이미지를 이미 오래 기다렸으면 다음 공지에는 남은 시간만 쓴다")
    @Test
    void should_shareImageWait() {
        ChatToolSession session = new ChatToolSession(Campus.CHEONAN, null, "질문", answer);
        assertThat(session.imageWait()).isEqualTo(Duration.ofSeconds(30));
        session.waitedForImages(Duration.ofSeconds(25));
        assertThat(session.imageWait()).isEqualTo(Duration.ofSeconds(5));
    }

    private void saveImageContent(Announcement announcement, String content) {
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title(announcement.getAnnouncementTitle()).content(content)
                .hasImage(true).attachments(List.of()).fetchedAt(LocalDateTime.now()).build()));
    }

    @DisplayName("진행 중인 공지를 물으면 오래된 공지를 빼고 본문의 신청 기간을 함께 보낸다")
    @Test
    void should_findOngoingAnnouncements() {
        saveAnnouncement("작년 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 200);
        assertThat(chatTools.searchAnnouncements("공모전", null, null, null, true, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.notice()).contains("최근 90일"));
        assertThat(chatTools.searchAnnouncements("공모전", null, null, null, null, context)).isInstanceOfSatisfying(
                AnnouncementSearch.class, found -> assertThat(found.notice()).contains("지난 공지"));

        saveAnnouncement("영상 공모전 결과 안내", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        saveAnnouncement("수기 공모전 수상팀 발표", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        Announcement open = saveAnnouncement("창업 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        Announcement poster = saveAnnouncement("포스터 경진대회", Category.STUDENT_NEWS, Campus.ALL, null, 2);
        when(contentReader.read(open)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(open.getId()).title(open.getAnnouncementTitle()).content("시상: 100만원\n접수기간\n2026. 12. 1. ~ 12. 31.\n문의: 041-850-1234")
                .attachments(List.of()).fetchedAt(LocalDateTime.now()).build()));
        when(contentReader.read(poster)).thenThrow(new IllegalStateException());

        assertThat(chatTools.searchAnnouncements("공모전", null, null, null, true, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> {
                    assertThat(found.announcements()).extracting(AnnouncementItem::title)
                            .containsExactly("창업 공모전", "포스터 경진대회");
                    assertThat(found.announcements()).extracting(AnnouncementItem::periods).containsExactly(
                            List.of("접수기간 2026. 12. 1. ~ 12. 31."), List.of("본문에서 기간을 확인하지 못함"));
                });

        answer.append(new ChatResponse(List.of(new Generation(new AssistantMessage("- 창업공모전: 12월 31일까지예요.")))));
        assertThat(sources()).containsExactly(ChatSource.announcement(open));
    }

    @DisplayName("진행 중인 것을 찾을 때 합격자가 신청하는 공지는 남기고 결과 발표만 뺀다")
    @Test
    void should_keepApplicationForPassedStudents() {
        saveAnnouncement("생활관 신입생(수시합격자) 입실신청 안내문", Category.DORMITORY, Campus.ALL, null, 0);
        saveAnnouncement("생활관 조리원 최종합격자 공고", Category.DORMITORY, Campus.ALL, null, 0);
        saveAnnouncement("생활관 서포터즈 모집 결과 안내", Category.DORMITORY, Campus.ALL, null, 0);

        assertThat(titles(chatTools.searchAnnouncements("생활관", null, null, null, true, context)))
                .containsExactly("생활관 신입생(수시합격자) 입실신청 안내문");
    }

    @DisplayName("장학금과 근로를 함께 물으면 따로 찾고, 공지가 많은 쪽이 다른 쪽을 밀어내지 않는다")
    @Test
    void should_searchTopicsSeparately() {
        for (int i = 0; i < 20; i++) {
            saveAnnouncement("국가근로 장학생 모집 " + i, Category.STUDENT_NEWS, Campus.ALL, null, 0);
        }
        saveAnnouncement("재단 장학생 선발", Category.STUDENT_NEWS, Campus.ALL, null, 5);
        saveAnnouncement("기부장학금 2차 안내", Category.STUDENT_NEWS, Campus.ALL, null, 6);

        assertThat(titles(chatTools.searchAnnouncements("장학금 신청, 근로 모집", null, null, null, true, context)))
                .hasSize(15).contains("재단 장학생 선발", "기부장학금 2차 안내", "국가근로 장학생 모집 19");
        assertThat(titles(chatTools.searchAnnouncements("장학금 신청", null, null, null, true, context)))
                .containsExactly("재단 장학생 선발", "기부장학금 2차 안내");
    }

    @DisplayName("학교가 지운 공지는 검색 결과와 출처에서 빼고 다음 공지로 채우며, 그 공지를 물으면 지워졌다고 알린다")
    @Test
    void should_excludeDeletedAnnouncements() {
        for (int i = 0; i < 15; i++) {
            saveAnnouncement("근로 모집 " + i, Category.STUDENT_NEWS, Campus.ALL, null, 2);
        }
        Announcement deleted = saveAnnouncement("근로 모집 우체국", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        when(contentReader.read(deleted)).thenAnswer(invocation -> Optional.of(entityManager.persistAndFlush(
                AnnouncementContent.builder().announcementId(deleted.getId()).title(deleted.getAnnouncementTitle())
                        .content("").attachments(List.of()).deleted(true).fetchedAt(LocalDateTime.now()).build())));

        assertThat(titles(chatTools.searchAnnouncements("근로", null, null, null, true, context)))
                .hasSize(15).doesNotContain("근로 모집 우체국");
        assertThat(titles(chatTools.searchAnnouncements("근로", null, null, null, null, context)))
                .isNotEmpty().doesNotContain("근로 모집 우체국");
        verify(contentReader, times(1)).read(deleted);

        assertThat(chatTools.searchAnnouncements("우체국 근로", null, null, null, null, context))
                .extracting("deleted").asString().contains("삭제됐다", "근로 모집 우체국");
        assertThat(chatTools.searchAnnouncements("우체국", null, null, null, true, context))
                .isInstanceOfSatisfying(Notice.class, notice -> assertThat(notice.notice()).contains("삭제됐다"));
        assertThat(sources()).isEmpty();

        saveAnnouncement("작년 우체국 모집", Category.STUDENT_NEWS, Campus.ALL, null, 365);
        assertThat(chatTools.searchAnnouncements("우체국", null, null, null, null, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> {
                    assertThat(found.announcements()).hasSize(1);
                    assertThat(found.deleted()).contains("삭제됐다", "근로 모집 우체국");
                });
        assertThat(chatTools.searchAnnouncements("근로", null, null, null, null, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> assertThat(found.deleted()).contains("삭제됐다"));
    }

    @DisplayName("본문을 읽다가 지워진 것을 알게 된 공지는 출처로 남기지 않는다")
    @Test
    void should_excludeSource_when_deletedIsFoundLater() {
        Announcement deleted = saveAnnouncement("창업 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        chatTools.searchAnnouncements("공모전", null, null, null, null, context);
        when(contentReader.read(deleted)).thenReturn(Optional.of(deletedContent(deleted, LocalDateTime.now())));

        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOf(Notice.class);
        assertThat(answer.close(ChatMessageStatus.STOPPED).sources()).isEmpty();
    }

    @DisplayName("지워졌다는 표시가 오래됐으면 다시 확인한다")
    @Test
    void should_checkAgain_when_deletedMarkIsOld() {
        Announcement restored = saveAnnouncement("창업 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 10);
        entityManager.persistAndFlush(deletedContent(restored, LocalDateTime.now().minusDays(8)));

        assertThat(titles(chatTools.searchAnnouncements("공모전", null, null, null, null, context)))
                .containsExactly("창업 공모전");
        verify(contentReader).read(restored);
    }

    private AnnouncementContent deletedContent(Announcement announcement, LocalDateTime fetchedAt) {
        return AnnouncementContent.builder().announcementId(announcement.getId())
                .title(announcement.getAnnouncementTitle()).content("").attachments(List.of())
                .deleted(true).fetchedAt(fetchedAt).build();
    }

    @DisplayName("진행 중인 공지의 신청 기간에 날짜와 요일이 맞지 않으면 알린다")
    @Test
    void should_explain_when_periodHasWrongWeekday() {
        LocalDate deadline = today.plusDays(6);
        Announcement announcement = saveAnnouncement("창업 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        String wrong = "%d. %d. %d.(%s)".formatted(deadline.getYear(), deadline.getMonthValue(), deadline.getDayOfMonth(),
                deadline.plusDays(1).getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN));
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title("창업 공모전").content("신청기한: ~ " + wrong + "까지")
                .attachments(List.of()).fetchedAt(LocalDateTime.now()).build()));

        assertThat(chatTools.searchAnnouncements("공모전", null, null, null, true, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> assertThat(found.announcements())
                        .singleElement().satisfies(item -> assertThat(item.periods()).hasSize(2).last().asString()
                                .contains(wrong, "문의처에 확인")));
    }

    @DisplayName("전에 저장한 본문으로 답할 때는 읽은 날짜와 바뀌었을 수 있다는 것을 알린다")
    @Test
    void should_explain_when_contentIsOutdated() {
        Announcement announcement = saveAnnouncement("창업 공모전", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title("창업 공모전").content("접수기간: 12. 20.까지")
                .attachments(List.of()).fetchedAt(LocalDateTime.now().minusDays(3)).build()));

        assertThat(chatTools.searchAnnouncements("공모전", null, null, null, true, context))
                .isInstanceOfSatisfying(AnnouncementSearch.class, found -> assertThat(found.announcements())
                        .singleElement().satisfies(item -> assertThat(item.periods()).hasSize(2).last().asString()
                                .contains(today.minusDays(3).toString(), "바뀌었을 수")));
        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.notice()).contains(today.minusDays(3).toString(), "바뀌었을 수"));
    }

    @DisplayName("본문의 비율을 잘못 읽지 않도록 비율 옆에 계산한 값을 붙인다")
    @Test
    void should_addPercents() {
        Announcement announcement = saveAnnouncement("계절수업 환불", Category.STUDENT_NEWS, Campus.ALL, null, 0);
        when(contentReader.read(announcement)).thenReturn(Optional.of(AnnouncementContent.builder()
                .announcementId(announcement.getId()).title("계절수업 환불")
                .content("수강료의 6분의 5, 수강료의 2분의1, 수강료의 6분의 5").attachments(List.of())
                .fetchedAt(LocalDateTime.now()).build()));
        chatTools.searchAnnouncements("환불", null, null, null, null, context);

        assertThat(chatTools.readAnnouncement(1, context)).isInstanceOfSatisfying(AnnouncementDetail.class,
                detail -> assertThat(detail.content())
                        .isEqualTo("수강료의 6분의 5(약 83%), 수강료의 2분의1(약 50%), 수강료의 6분의 5(약 83%)"));
    }

    @DisplayName("셔틀버스 시간표를 정류장 순서로 정리하고, 운행 공지가 없으면 운행한다고 단정하지 않게 한다")
    @Test
    void should_findShuttles() {
        saveShuttle();

        assertThat(shuttles().operations()).singleElement()
                .satisfies(operation -> assertThat(operation.status()).contains("알 수 없다", "방학"));
        assertThat(shuttles().notice()).contains("공휴일");
        assertThat(shuttles().routes()).singleElement().satisfies(route -> {
            assertThat(route.route()).isEqualTo("천안캠 → 신관캠");
            assertThat(route.nextDeparture()).endsWith("08:00");
            assertThat(route.timetable()).containsExactly("1호차: 천안캠 08:00 출발 → 신관캠 09:00 도착");
        });
    }

    @DisplayName("셔틀버스 운행이 끝났으면 다음 출발 시각을 빼고 종료 공지를 출처로 남긴다")
    @Test
    void should_tellShuttleEnded() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행 안내", 100, "운행 시간표를 안내합니다.");
        saveOperationNotice("2학기 순환버스 운행종료 안내", 10, endingAt(today.minusDays(1)));
        saveOperationNotice("순환버스 설문조사", 1, "설문");
        saveOperationNotice("2학기 학생 무료등교버스 운행 안내", 1, "등교버스");

        assertThat(shuttles().operations()).singleElement().satisfies(operation -> {
            assertThat(operation.bus()).isEqualTo("순환버스");
            assertThat(operation.status()).contains(ChatTools.formatDate(today.minusDays(1)), "지금은 운행하지 않는다");
            assertThat(operation.notices()).extracting(OperationNotice::title).containsExactly("2학기 순환버스 운행종료 안내");
        });
        assertThat(shuttles().routes()).singleElement().satisfies(route -> assertThat(route.nextDeparture()).isNull());
        assertThat(sources()).extracting(ChatSource::title).contains("2학기 순환버스 운행종료 안내");
    }

    @DisplayName("종료 공지가 올라왔어도 마지막 날까지는 다음 출발 시각을 알려 준다")
    @Test
    void should_keepDeparture_when_shuttleNotEndedYet() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행종료 안내", 3, endingAt(today.plusDays(7)));

        assertThat(shuttles().operations().get(0).status()).contains("까지만 운행한다");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNotNull();
    }

    @DisplayName("종료일을 읽지 못하거나 새 학기 운행을 앞두고 있으면 다음 출발 시각을 빼고 확인하게 한다")
    @Test
    void should_hideDeparture_when_operationIsUncertain() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행종료 안내", 80, null);
        assertThat(shuttles().operations().get(0).status()).contains("단정하지 않는다");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNull();

        saveOperationNotice("1학기 순환버스 운행 안내", 5, "개강에 따라 운행합니다.");
        assertThat(shuttles().operations().get(0).status()).contains("개강일");
        assertThat(shuttles().operations().get(0).notices()).hasSize(2);
        assertThat(shuttles().routes().get(0).nextDeparture()).isNull();
    }

    @DisplayName("학기 중에는 운행 안내와 변경 공지를 함께 보내고 다음 출발 시각을 알려 준다")
    @Test
    void should_sendOperationNotices_duringSemester() {
        saveShuttle();
        saveOperationNotice("1학기 순환버스 운행종료 안내", 150, endingAt(today.minusDays(140)));
        saveOperationNotice("2학기 순환버스 운행 안내", 60, "운행 시간표를 안내합니다.");
        saveSchedule("2학기 개강", 50);

        assertThat(shuttles().operations().get(0).status()).contains("끝났다는 공지는 없다");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNotNull();
    }

    @DisplayName("방학에 다른 공지가 여러 건 올라와도 개강 전까지는 운행하지 않는다고 본다")
    @Test
    void should_stayEnded_untilSemesterOpens() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행종료 안내", 60, endingAt(today.minusDays(50)));
        for (int i = 0; i < 9; i++) {
            saveOperationNotice("순환버스 노선 개편 안내 " + i, 40 - i, "노선을 개편합니다.");
        }
        saveSchedule("동계 계절학기 개강", 45);
        saveSchedule("1학기 개강", -20);

        assertThat(shuttles().operations().get(0).status())
                .contains("지금은 운행하지 않는다", ChatTools.formatDate(today.plusDays(20)));
        assertThat(shuttles().operations().get(0).notices()).extracting(OperationNotice::title)
                .containsExactly("순환버스 노선 개편 안내 8", "2학기 순환버스 운행종료 안내");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNull();
    }

    @DisplayName("개강했으면 운행 안내가 최근에 올라왔어도 다음 출발 시각을 알려 준다")
    @Test
    void should_tellDeparture_when_semesterOpened() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행종료 안내", 90, endingAt(today.minusDays(80)));
        saveOperationNotice("1학기 순환버스 운행 안내", 19, "개강에 따라 운행합니다.");
        saveSchedule("2027. 1학기 개강", 8);

        assertThat(shuttles().operations().get(0).status()).contains("끝났다는 공지는 없다");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNotNull();
    }

    @DisplayName("일부 노선만 끝났으면 같은 종류의 버스가 모두 끝났다고 하지 않는다")
    @Test
    void should_keepOtherRoutes_when_oneRouteEnded() {
        saveShuttle();
        saveOperationNotice("순환버스 예산 노선 운행 종료 안내", 10, endingAt(today.minusDays(5)));
        saveOperationNotice("순환버스 시간 변경 안내", 3, "변경");
        saveOperationNotice("순환버스 이용 안내", 2, "이용");

        assertThat(shuttles().operations().get(0).status()).contains("일부 노선만");
        assertThat(shuttles().operations().get(0).notices()).extracting(OperationNotice::title)
                .containsExactly("순환버스 이용 안내", "순환버스 예산 노선 운행 종료 안내");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNotNull();
    }

    @DisplayName("종료 노선이 전 구간이면 제목에 노선이 있어도 모두 끝난 것으로 본다")
    @Test
    void should_endAll_when_contentSaysAllRoutes() {
        saveShuttle();
        saveOperationNotice("공주-천안 순환버스 운행 종료 안내", 10,
                endingAt(today.minusDays(5)) + "\n2. 운행 종료 노선 및 시간표: 전 구간(붙임1 참조)");

        assertThat(shuttles().operations().get(0).status()).contains("지금은 운행하지 않는다");
        assertThat(shuttles().routes().get(0).nextDeparture()).isNull();
    }

    @DisplayName("셔틀 종료 공지가 있어도 답변에서 말한 다른 공지를 출처로 남긴다")
    @Test
    void should_keepMentionedSource_withShuttleNotice() {
        saveShuttle();
        saveOperationNotice("2학기 순환버스 운행종료 안내", 10, endingAt(today.minusDays(1)));
        saveAnnouncement("푸른등대 기부장학금 신청", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        saveAnnouncement("미래인재 장학금 선발", Category.STUDENT_NEWS, Campus.ALL, null, 1);
        shuttles();
        chatTools.searchAnnouncements("장학금", null, null, null, null, context);
        answer.append(new ChatResponse(List.of(new Generation(
                new AssistantMessage("셔틀은 끝났어요. 푸른등대 기부장학금 신청 공지가 있어요.")))));

        assertThat(sources()).extracting(ChatSource::title)
                .contains("푸른등대 기부장학금 신청", "2학기 순환버스 운행종료 안내")
                .doesNotContain("미래인재 장학금 선발");
    }

    @DisplayName("띄어쓰기가 다른 종료일도 읽고, 숫자가 끊긴 날짜는 읽지 않는다")
    @Test
    void should_findShuttleEndDate() {
        assertThat(ShuttleOperationFinder.findEndDate("1 . 운행 종료일 : 2026. 6. 18.( 목 )")).isEqualTo("2026-06-18");
        assertThat(ShuttleOperationFinder.findEndDate("1. 운행종료일: 2026. 12. 18.(금)까지 운행")).isEqualTo("2026-12-18");
        assertThat(ShuttleOperationFinder.findEndDate("운행종료일: 2026. 12. 1 8.(금)")).isNull();
        assertThat(ShuttleOperationFinder.findEndDate("운행종료일: 2026. 1 2. 18.(금)")).isNull();
        assertThat(ShuttleOperationFinder.findEndDate(null)).isNull();
    }

    @DisplayName("조회에 실패하면 내부 오류 내용 없이 정해진 안내만 보낸다")
    @Test
    void should_hideInternalError() {
        when(shuttleRepository.findByCampusesContains(any())).thenThrow(new IllegalStateException("device-id secret"));

        assertThat(chatTools.getShuttles(null, context)).isInstanceOfSatisfying(Notice.class,
                notice -> assertThat(notice.notice()).doesNotContain("secret"));
        assertThat(sources()).isEmpty();
    }

    private void reply(String text) {
        answer.append(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
    }

    private void saveSchedule(String contents, int daysAgo) {
        entityManager.persist(AcademicCalendar.builder().contents(contents)
                .startDate(today.minusDays(daysAgo)).endDate(today.minusDays(daysAgo)).build());
    }

    private void saveShuttle() {
        Shuttle shuttle = Shuttle.builder().origin("천안캠").destination("신관캠").shuttleType(ShuttleType.CIRCULAR_BUS)
                .operatingDays(EnumSet.allOf(DayOfWeek.class)).build();
        shuttle.getShuttleBuses().add(ShuttleBus.builder().busName("1호차").shuttle(shuttle).shuttleTimes(List.of(
                new ShuttleTime(2, "신관캠", LocalTime.of(9, 0)),
                new ShuttleTime(1, "천안캠", LocalTime.of(8, 0)))).build());
        when(shuttleRepository.findByCampusesContains(Campus.CHEONAN)).thenReturn(List.of(shuttle));
    }

    private Shuttles shuttles() {
        return (Shuttles) chatTools.getShuttles(null, context);
    }

    private String endingAt(LocalDate date) {
        return "1. 운행 종료일: %d. %d. %d.까지 운행".formatted(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    /** @param content 원문에 연결하지 못한 경우 null */
    private void saveOperationNotice(String title, int daysAgo, String content) {
        Announcement announcement = saveAnnouncement(title, Category.STUDENT_NEWS, Campus.ALL, null, daysAgo);
        when(contentReader.read(announcement)).thenReturn(Optional.ofNullable(content).map(text ->
                AnnouncementContent.builder().announcementId(announcement.getId()).title(title).content(text)
                        .attachments(List.of()).fetchedAt(LocalDateTime.now()).build()));
    }

    /** 중지로 닫으면 답변 내용이 없어도 그때까지의 출처를 받는다. */
    private List<ChatSource> sources() {
        return answer.close(ChatMessageStatus.STOPPED).sources();
    }

    private List<CafeteriaMeals> meals(Object result) {
        return ((Meals) result).cafeterias();
    }

    private List<String> titles(Object result) {
        return ((AnnouncementSearch) result).announcements().stream().map(AnnouncementItem::title).toList();
    }

    private Department saveDepartment(String name, boolean collecting, LocalDateTime lastCollectedAt) {
        return entityManager.persist(Department.builder().name(name).college("대학")
                .homepageUrl("https://dept.kongju.ac.kr").collecting(collecting)
                .lastCollectedAt(lastCollectedAt).build());
    }

    private Announcement saveAnnouncement(String title, Category category, Campus campus, Department department,
                                          int daysAgo) {
        return entityManager.persist(Announcement.builder().announcementTitle(title)
                .announcementUrl("https://www.kongju.ac.kr/" + title).announcementDate(today.minusDays(daysAgo))
                .campus(campus).category(category).tag(Tag.ETC).department(department).build());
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
