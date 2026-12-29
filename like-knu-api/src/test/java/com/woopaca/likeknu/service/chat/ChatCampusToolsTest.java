package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.CampusFacilityCategory;
import com.woopaca.likeknu.CampusPlaceType;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.WebsiteCategory;
import com.woopaca.likeknu.WebsiteNotice;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.controller.dto.website.WebsiteResponse;
import com.woopaca.likeknu.entity.CampusPlace;
import com.woopaca.likeknu.entity.CampusPlaceFacility;
import com.woopaca.likeknu.entity.Website;
import com.woopaca.likeknu.service.CampusPlaceService;
import com.woopaca.likeknu.service.WebsiteService;
import com.woopaca.likeknu.service.chat.ChatCampusTools.ClubItem;
import com.woopaca.likeknu.service.chat.ChatCampusTools.Clubs;
import com.woopaca.likeknu.service.chat.ChatCampusTools.PlaceItem;
import com.woopaca.likeknu.service.chat.ChatCampusTools.Places;
import com.woopaca.likeknu.service.chat.ChatCampusTools.Websites;
import com.woopaca.likeknu.service.chat.ChatSource.Type;
import com.woopaca.likeknu.service.chat.ChatTools.Notice;
import com.woopaca.likeknu.service.chat.NamedSourceFinder.NamedSource;
import com.woopaca.univclub.club.domain.Category;
import com.woopaca.univclub.club.domain.Club;
import com.woopaca.univclub.club.repository.ClubRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatCampusToolsTest {

    private final CampusPlaceService placeService = mock(CampusPlaceService.class);
    private final WebsiteService websiteService = mock(WebsiteService.class);
    private final ClubRepository clubRepository = mock(ClubRepository.class);
    private final ChatCampusTools tools = new ChatCampusTools(
            new CampusPlaceFinder(placeService), websiteService, clubRepository);
    private final ChatAnswer answer = new ChatAnswer(new ChatTurn("대화", 1L, Campus.CHEONAN, null, "질문", null, List.of()),
            new ChatUsageMeter(ChatPrice.CLAUDE_HAIKU_5_5));
    private final ToolContext context = new ToolContext(
            new ChatToolSession(Campus.CHEONAN, null, "질문", answer).toContext());
    private final List<CampusPlaceResponse> places = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(placeService.getActivePlaces()).thenReturn(places);
        savePlace(1L, Campus.CHEONAN, "학생회관", null, facility(1, "편의점", CampusFacilityCategory.CONVENIENCE),
                facility(1, "카페테리아(포롱)", CampusFacilityCategory.CAFE), facility(2, "학생상담센터", null));
        savePlace(2L, Campus.CHEONAN, "제8공학관", "8공학관,8공", facility(-1, "학군단(ROTC)", null),
                facility(8, "컴퓨터공학과 사무실", null));
        savePlace(3L, Campus.CHEONAN, "챌린지하우스", "기숙사,생활관");
        savePlace(4L, Campus.CHEONAN, "용주학사", "기숙사,생활관");
        savePlace(5L, Campus.SINGWAN, "웅비학생회관", "학생회관", facility(1, "프린세스", CampusFacilityCategory.CAFE));
        savePlace(6L, Campus.YESAN, "산업과학관", "산과대", facility(1, "식품공학과", null));
        savePlace(7L, Campus.SINGWAN, "문화체육관", null);
        savePlace(8L, Campus.SINGWAN, "체육관", null);
    }

    @DisplayName("건물을 찾으면 층별 시설을, 시설을 찾으면 있는 건물과 층을 알려 준다")
    @Test
    void should_findPlaces() {
        assertThat(places("학생회관", null).places()).singleElement().satisfies(place -> {
            assertThat(place.campus()).isEqualTo("천안캠");
            assertThat(place.floors()).containsEntry("1층", List.of("편의점", "카페테리아(포롱)"))
                    .containsEntry("2층", List.of("학생상담센터"));
        });
        assertThat(sources()).containsExactly(new ChatSource(Type.PLACE, "천안캠 학생회관", Campus.CHEONAN, "1", null, null));

        for (String keyword : List.of("컴퓨터공학과 사무실", "컴퓨터공학과 과사무실", "8공 컴퓨터공학과")) {
            assertThat(places(keyword, null).places()).singleElement().satisfies(place -> {
                assertThat(place.name()).isEqualTo("제8공학관");
                assertThat(place.found()).containsExactly("8층 컴퓨터공학과 사무실");
                assertThat(place.floors()).isNull();
            });
        }
        assertThat(places("ROTC", null).places().get(0).found()).containsExactly("지하 1층 학군단(ROTC)");
    }

    @DisplayName("학생이 쓰는 말과 시설 종류로도 찾는다")
    @Test
    void should_findPlaces_byStudentWords() {
        assertThat(places("매점", null).places()).extracting(PlaceItem::name).containsExactly("학생회관");
        assertThat(places("학생회관 편의점", null).places().get(0).found()).containsExactly("1층 편의점");
        assertThat(places("카페", Campus.SINGWAN).places().get(0).found()).containsExactly("1층 프린세스");
        assertThat(places("식품공학과 사무실", Campus.YESAN).places().get(0).found()).containsExactly("1층 식품공학과");
        assertThat(places("체육관", Campus.SINGWAN).places()).extracting(PlaceItem::name)
                .containsExactly("체육관", "문화체육관");
    }

    @DisplayName("학생의 캠퍼스에 없으면 다른 캠퍼스에서 찾았다고 알리고, 어디에도 없으면 없다고 단정하지 않게 한다")
    @Test
    void should_findPlaces_inOtherCampus() {
        assertThat(places("산업과학관", null)).satisfies(found -> {
            assertThat(found.notice()).contains("천안캠에서는 찾지 못해");
            assertThat(found.places()).extracting(PlaceItem::campus).containsExactly("예산캠");
        });
        for (String keyword : List.of("수영장", "사무실 수영장", "어디", " ")) {
            assertThat(tools.findPlaces(keyword, null, context)).isInstanceOf(Notice.class);
        }
    }

    @DisplayName("여러 곳을 찾으면 답변에서 이름을 말한 곳만 말한 순서대로 보여 준다")
    @Test
    void should_showOnlyMentionedPlaces() {
        assertThat(places("기숙사", null).places()).hasSize(2);
        places("체육관", Campus.SINGWAN);
        reply("용주학사가 있어요. 운동은 문화체육관에서 할 수 있어요. 챌린지 하우스도 기숙사예요.");

        assertThat(sources()).extracting(ChatSource::title)
                .containsExactly("천안캠 용주학사", "신관캠 문화체육관", "천안캠 챌린지하우스");
    }

    @DisplayName("검색어에 적힌 캠퍼스에서 찾는다")
    @Test
    void should_findInCampusOfKeyword() {
        for (String keyword : List.of("신관캠 학생회관", "신관캠퍼스 학생회관", "신관 학생회관")) {
            assertThat(places(keyword, null)).satisfies(found -> {
                assertThat(found.places()).extracting(PlaceItem::name).containsExactly("웅비학생회관");
                assertThat(found.notice()).doesNotContain("찾지 못해");
            });
        }
        saveClubs(club(1L, "드라코스", com.woopaca.univclub.club.domain.Campus.CHEONAN, Category.PERFORMANCE, "밴드").build(),
                club(2L, "봉황", com.woopaca.univclub.club.domain.Campus.SINGWAN, Category.PERFORMANCE, "밴드").build(),
                club(3L, "웅검회", com.woopaca.univclub.club.domain.Campus.SINGWAN, Category.SPORTS, "검도").build());
        assertThat(clubs("신관캠 밴드", null).clubs()).extracting(ClubItem::name).containsExactly("봉황");
        assertThat(clubs("신관캠 동아리", null)).satisfies(found -> {
            assertThat(found.clubs()).extracting(ClubItem::name).containsExactlyInAnyOrder("봉황", "웅검회");
            assertThat(found.notice()).doesNotContain("맞는 동아리는 없어");
        });
    }

    @DisplayName("사무실을 붙여 써도 찾는다")
    @Test
    void should_findOffice_when_attached() {
        savePlace(9L, Campus.SINGWAN, "사범1관", null, facility(1, "영어교육과 학과사무실", null),
                facility(1, "영어교육과 교수연구실", null));
        for (String keyword : List.of("영어교육과사무실", "영어교육과학과사무실", "영어교육과 사무실")) {
            assertThat(places(keyword, Campus.SINGWAN).places().get(0).found())
                    .containsExactly("1층 영어교육과 학과사무실");
        }
        assertThat(places("식품공학과사무실", Campus.YESAN).places().get(0).found()).containsExactly("1층 식품공학과");
    }

    @DisplayName("하나만 찾아도 답변에서 다른 곳을 말하면 보여 주지 않는다")
    @Test
    void should_notShowOnlyPlace_when_answerNamesAnother() {
        places("ROTC", null);
        places("학생회관", null);
        reply("학생회관에 있어요.");
        assertThat(sources()).extracting(ChatSource::id).containsExactly("1");
    }

    @DisplayName("다른 말에 섞인 짧은 이름으로는 카드를 보여 주지 않는다")
    @Test
    void should_notFindName_insideAnotherWord() {
        List<NamedSource> clubs = Stream.of("라온", "동선", "DF", "IF", "L&S", "웅비학생회관")
                .map(name -> new NamedSource(name, new ChatSource(Type.CLUB, name, null, name, null, null)))
                .toList();
        NamedSourceFinder finder = new NamedSourceFinder(clubs);

        assertThat(finder.find("앱에 올라온 활동 선택지예요. 동 선택은 PDF와 IFRS로 해요.")).isEmpty();
        assertThat(finder.find("올라온 곳은 라온이에요. **IF**와 동선(연극), L&S, DF도 웅비 학생회관에 있어요."))
                .extracting(ChatSource::id).containsExactly("라온", "IF", "동선", "L&S", "DF", "웅비학생회관");
    }

    @DisplayName("학교 사이트는 모두 알려 주고 답변에서 말한 사이트만 보여 준다")
    @Test
    void should_findWebsites() {
        when(websiteService.getActiveWebsites()).thenReturn(List.of(
                website("portal", "포털 (통합정보시스템)", "https://portal.kongju.ac.kr", null),
                website("lms", "스마트학습관리시스템 (LMS)", "https://knulms.kongju.ac.kr", null),
                website("certpia", "증명서 발급 안내", null, new WebsiteNotice("증명서 발급 안내", "PC 전용이에요.",
                        List.of(new WebsiteNotice.NoticeItem("PC 출력", "프린터 출력")), Map.of("cheonan", "제9공학관 1층")))));

        Websites found = (Websites) tools.findWebsites(context);
        assertThat(found.websites()).hasSize(3);
        assertThat(found.websites().get(2).howTo())
                .containsExactly("PC 출력: 프린터 출력", "천안캠 무인발급기 (무료): 제9공학관 1층", "PC 전용이에요.");
        assertThat(found.toString()).doesNotContain("https://");

        reply("성적은 포털에서 볼 수 있어요. 성적증명서는 증명서 발급 안내를 확인해 주세요.");
        assertThat(sources()).containsExactly(
                new ChatSource(Type.WEBSITE, "포털 (통합정보시스템)", null, "portal", "https://portal.kongju.ac.kr", null),
                new ChatSource(Type.WEBSITE, "증명서 발급 안내", null, "certpia", null, null));
    }

    @DisplayName("증명서 안내는 제목을 말하지 않아도 증명서 종류를 말하면 보여 준다")
    @Test
    void should_showCertificateGuide_when_answerNamesCertificate() {
        when(websiteService.getActiveWebsites()).thenReturn(List.of(
                website("lms", "스마트학습관리시스템 (LMS)", "https://knulms.kongju.ac.kr", null),
                website("certpia", "증명서 발급 안내", null, new WebsiteNotice("증명서 발급 안내", null, null, null))));
        tools.findWebsites(context);

        reply("과제는 다른 곳에서 발급해요.");
        assertThat(sources()).isEmpty();
        reply("재학증명서는 무인발급기에서 뗄 수 있어요.");
        assertThat(sources()).extracting(ChatSource::id).containsExactly("certpia");
    }

    @DisplayName("동아리의 모집 기간, 가입 방법, 연락처, 신청 주소는 AI에 주지 않고 소개에 적힌 연락처도 가린다")
    @Test
    void should_hideClubContact() {
        saveClubs(club(1L, "드라코스", com.woopaca.univclub.club.domain.Campus.CHEONAN, Category.PERFORMANCE, "밴드")
                .introduction("즐겁게 연주해요. 문의 010-0000-0000").contact("비밀연락처").recruitmentPeriod("비밀기간")
                .membershipMethod("비밀방법").recruitmentUrl("https://secret.example").build());

        Clubs found = clubs("밴드 동아리", null);

        assertThat(found.clubs()).containsExactly(new ClubItem("드라코스", "천안캠", "공연", "밴드",
                "즐겁게 연주해요. 문의 " + PersonalInfoMasker.MASK));
        assertThat(found.toString()).doesNotContain("비밀", "secret");
        assertThat(sources()).containsExactly(new ChatSource(Type.CLUB, "천안캠 드라코스", Campus.CHEONAN, "1", null, null));
    }

    @DisplayName("맞는 동아리가 없으면 다른 캠퍼스를 찾고, 그래도 없으면 비슷한 것을 고를 수 있게 모두 알려 준다")
    @Test
    void should_findClubs() {
        saveClubs(club(1L, "멋쟁이사자처럼", com.woopaca.univclub.club.domain.Campus.CHEONAN, Category.ACADEMIC, "프로그래밍").build(),
                club(2L, "드라코스", com.woopaca.univclub.club.domain.Campus.CHEONAN, Category.PERFORMANCE, "밴드").build(),
                club(3L, "웅검회", com.woopaca.univclub.club.domain.Campus.SINGWAN, Category.SPORTS, "검도").build());

        assertThat(clubs(null, null).clubs()).extracting(ClubItem::name).containsExactly("멋쟁이사자처럼", "드라코스");
        assertThat(clubs(null, null).counts()).containsExactly(
                Map.entry("전체", 2L), Map.entry("천안캠", 2L), Map.entry("학술", 1L), Map.entry("공연", 1L));
        assertThat(clubs(null, Campus.ALL).counts())
                .containsEntry("전체", 3L).containsEntry("신관캠", 1L).containsEntry("체육", 1L);
        assertThat(clubs("공연", null).clubs()).extracting(ClubItem::name).containsExactly("드라코스");
        assertThat(clubs("검도", null)).satisfies(found -> {
            assertThat(found.notice()).contains("천안캠에서는 찾지 못해");
            assertThat(found.clubs()).extracting(ClubItem::campus).containsExactly("신관캠");
        });
        assertThat(clubs("코딩", null)).satisfies(found -> {
            assertThat(found.notice()).contains("비슷한 동아리라고");
            assertThat(found.clubs()).hasSize(2);
        });
    }

    @DisplayName("등록된 동아리가 없거나 동아리 DB에 연결하지 못하면 안내만 돌려준다")
    @Test
    void should_explain_when_clubsAreUnavailable() {
        saveClubs();
        assertThat(tools.findClubs(null, null, context)).isInstanceOf(Notice.class);
        when(clubRepository.findAll()).thenThrow(new IllegalStateException("db secret"));
        assertThat(tools.findClubs("밴드", null, context)).isInstanceOfSatisfying(Notice.class,
                notice -> assertThat(notice.notice()).doesNotContain("secret"));
    }

    private Places places(String keyword, Campus campus) {
        return (Places) tools.findPlaces(keyword, campus, context);
    }

    private Clubs clubs(String keyword, Campus campus) {
        return (Clubs) tools.findClubs(keyword, campus, context);
    }

    private void reply(String text) {
        answer.append(new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
    }

    /** 한 번 닫으면 더 바뀌지 않으므로 다시 볼 때를 위해 연다. */
    private List<ChatSource> sources() {
        List<ChatSource> sources = answer.close(ChatMessageStatus.STOPPED).sources();
        ReflectionTestUtils.setField(answer, "closed", false);
        return sources;
    }

    private void savePlace(Long id, Campus campus, String name, String keywords, CampusPlaceFacility... facilities) {
        CampusPlace place = CampusPlace.builder().campus(campus).name(name).type(CampusPlaceType.BUILDING)
                .latitude(BigDecimal.ONE).longitude(BigDecimal.ONE).keywords(keywords).active(true).build();
        ReflectionTestUtils.setField(place, "id", id);
        places.add(CampusPlaceResponse.of(place, List.of(facilities)));
    }

    private CampusPlaceFacility facility(Integer floor, String name, CampusFacilityCategory category) {
        return CampusPlaceFacility.builder().floor(floor).name(name).category(category).active(true).build();
    }

    private WebsiteResponse website(String code, String title, String url, WebsiteNotice notice) {
        return WebsiteResponse.of(Website.builder().code(code).title(title).description("설명").url(url).notice(notice)
                .category(WebsiteCategory.ACADEMIC).keywords(notice == null ? "성적,과제" : "재학증명서,발급").active(true).build());
    }

    private void saveClubs(Club... clubs) {
        when(clubRepository.findAll()).thenReturn(List.of(clubs));
    }

    private Club.ClubBuilder club(Long id, String name, com.woopaca.univclub.club.domain.Campus campus,
                                  Category category, String tag) {
        return Club.builder().id(id).name(name).campus(campus).category(category).tag(tag);
    }
}
