package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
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
import com.woopaca.likeknu.service.chat.ChatTools.CafeteriaMeals;
import com.woopaca.likeknu.service.chat.ChatTools.Notice;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleItem;
import com.woopaca.likeknu.service.chat.ChatTools.ScheduleSearch;
import com.woopaca.likeknu.service.chat.ChatTools.Shuttles;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@Import({ChatTools.class, MenuService.class, ScheduleService.class, AnnouncementFinder.class})
class ChatToolsTest {

    /** MySQL 전용 SET 컬럼 때문에 H2에는 셔틀 테이블이 없다. */
    @MockitoBean
    private ShuttleRepository shuttleRepository;
    @MockitoBean
    private AnnouncementContentReader contentReader;
    @Autowired
    private ChatTools chatTools;
    @Autowired
    private TestEntityManager entityManager;

    private final LocalDate today = LocalDate.now();
    private final ChatAnswer answer = new ChatAnswer(new ChatTurn("대화", 1L, Campus.CHEONAN, null, "질문", List.of()),
            new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5));
    private final ToolContext context = new ToolContext(
            new ChatToolSession(Campus.CHEONAN, null, answer).toContext());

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

    @DisplayName("식단이 없는 날짜와 잘못된 날짜는 이유를 알려 준다")
    @Test
    void should_explain_when_mealDateIsInvalid() {
        assertThat(chatTools.getMeals(null, today.plusDays(7).toString(), null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.getMeals(null, today.minusDays(1).toString(), null, context)).isInstanceOf(Notice.class);
        assertThat(chatTools.getMeals(null, "내일", null, context)).isInstanceOf(Notice.class);
        assertThat(sources()).isEmpty();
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
        assertThat(sources()).hasSize(5).extracting(ChatSource::title).startsWith("교환학생 선발", "모집 신청 0");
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
        assertThat(sources()).isEmpty();
    }

    /** 중지로 닫으면 답변 내용이 없어도 그때까지의 출처를 받는다. */
    private List<ChatSource> sources() {
        return answer.close(ChatMessageStatus.STOPPED).sources();
    }

    @SuppressWarnings("unchecked")
    private List<CafeteriaMeals> meals(Object result) {
        return (List<CafeteriaMeals>) result;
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
