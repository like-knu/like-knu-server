package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.WebsiteNotice;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse.Facility;
import com.woopaca.likeknu.controller.dto.website.WebsiteResponse;
import com.woopaca.likeknu.service.WebsiteService;
import com.woopaca.likeknu.service.chat.CampusPlaceFinder.Found;
import com.woopaca.likeknu.service.chat.ChatTools.Notice;
import com.woopaca.likeknu.service.chat.NamedSourceFinder.NamedSource;
import com.woopaca.univclub.club.domain.Club;
import com.woopaca.univclub.club.repository.ClubRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 캠퍼스 장소, 학교 사이트, 동아리를 조회하는 도구. 모두 읽기 전용이다.
 */
@Component
@RequiredArgsConstructor
public class ChatCampusTools {

    private static final int MAX_PLACES = 8;
    /** 이보다 많이 찾으면 건물 안의 시설을 모두 보여 주지 않는다. */
    private static final int MAX_DETAILED_PLACES = 3;
    private static final int MAX_DETAILED_CLUBS = 5;
    /** '발급'처럼 다른 답변에도 나오는 짧은 말로는 카드를 고르지 않는다. */
    private static final int MIN_KEYWORD_LENGTH = 3;
    private static final String PLACE_NOTICE = "floors는 건물 안의 시설이다. 건물에 무엇이 있는지 물었을 때만 말한다. "
            + "가까운 건물, 운영 시간, 전화번호는 앱에 없으므로 추측하지 않는다. 위치는 답변 아래의 캠퍼스 맵에서 볼 수 있다.";
    private static final String CLUB_NOTICE = "동아리 수는 직접 세거나 어림잡지 말고 counts에 적힌 수만 말한다. "
            + "답변 아래의 동아리 화면은 답변에서 이름을 말한 동아리만 나온다. 이름을 말하지 않았으면 앱의 동아리 메뉴를 안내한다. "
            + "소개에 모집이나 연락처가 적혀 있어도 말하지 않는다. 학생이 묻지 않았으면 모집이나 가입 이야기를 꺼내지 않는다.";

    private final CampusPlaceFinder campusPlaceFinder;
    private final WebsiteService websiteService;
    private final ClubRepository clubRepository;

    @Tool(name = "find_places", description = """
            교내 건물과 건물 안의 시설(학과 사무실, 편의점, 카페, 열람실, 보건진료소, 상담센터 등)이 어디에 있는지 찾는다. \
            keyword는 '학생회관', '컴퓨터공학과 사무실', '편의점'처럼 찾는 곳의 이름만 넣고, 줄임말은 정식 이름으로 바꾼다.""")
    public Object findPlaces(
            @ToolParam(description = "찾는 건물이나 시설의 이름") String keyword,
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            ToolContext context
    ) {
        return ChatTools.run(context, "장소를 찾고 있어요", session -> {
            CampusKeyword target = CampusKeyword.of(keyword, campus, session);
            List<Campus> campuses = target.campuses();
            List<Found> inCampus = campusPlaceFinder.find(target.text(), campuses);
            List<Found> found = inCampus.isEmpty()
                    ? campusPlaceFinder.find(target.text(), ChatTools.resolveCampuses(Campus.ALL, session)) : inCampus;
            if (found.isEmpty()) {
                session.suggestNamedSources(List.of());
                return new Notice("앱의 캠퍼스 맵에 이 이름의 장소가 없다. 더 짧은 이름으로 한 번 더 찾아볼 수 있다. "
                        + "그래도 없으면 앱에서 찾지 못했다고 말하고, 학교에 없다고 단정하지 않는다.");
            }
            List<Found> places = found.stream().limit(MAX_PLACES).toList();
            session.suggestNamedSources(places.stream()
                    .map(Found::place)
                    .map(place -> new NamedSource(place.name(), ChatSource.place(place)))
                    .toList());
            List<String> notices = new ArrayList<>();
            if (inCampus.isEmpty()) {
                notices.add(campuses.get(0).getName() + "에서는 찾지 못해 다른 캠퍼스에서 찾았다. 다른 캠퍼스라고 먼저 밝힌다.");
            }
            if (found.size() > MAX_PLACES) {
                notices.add("찾은 " + found.size() + "곳 중 " + MAX_PLACES + "곳만 있다. 더 있다고 알린다.");
            }
            notices.add(PLACE_NOTICE);
            boolean isDetailed = places.size() <= MAX_DETAILED_PLACES;
            return new Places(String.join(" ", notices), places.stream()
                    .map(place -> toPlaceItem(place, isDetailed))
                    .toList());
        });
    }

    @Tool(name = "find_websites", description = """
            학생이 쓰는 학교 사이트(포털, LMS, 수강신청, 도서관, 기숙사, 취업, 학생메일, 단과대학 등)와 증명서 발급 방법을 조회한다. \
            성적 조회, 휴학 신청, 과제 제출, 증명서 발급처럼 어디에서 하는지 물으면 쓴다.""")
    public Object findWebsites(ToolContext context) {
        return ChatTools.run(context, "학교 사이트를 찾고 있어요", session -> {
            // 사이트가 많지 않고 '성적은 어디서 봐?'처럼 이름 없이 묻는 일이 많아, 모두 주고 AI가 고르게 한다.
            List<WebsiteResponse> websites = websiteService.getActiveWebsites();
            session.suggestNamedSources(websites.stream()
                    .flatMap(this::toNamedSources)
                    .toList());
            return new Websites("질문에 맞는 사이트만 골라 title에 적힌 이름 그대로 말한다. description과 keywords에 없는 기능이나 "
                    + "메뉴 위치는 추측하지 않는다. 증명서 발급 방법은 증명서를 물었을 때만 말한다. 사이트는 답변 아래에서 바로 열 수 있다.",
                    websites.stream().map(this::toWebsiteItem).toList());
        });
    }

    @Tool(name = "find_clubs", description = """
            동아리의 이름, 분야, 활동, 소개를 조회한다. 특정 동아리나 활동을 물으면 keyword에 '밴드'처럼 단어 하나를 넣고, \
            어떤 동아리가 있는지 물으면 비운다. 모집 기간, 가입 방법, 연락처는 없다.""")
    public Object findClubs(
            @ToolParam(required = false, description = "동아리 이름이나 활동") String keyword,
            @ToolParam(required = false, description = "캠퍼스. 비우면 학생이 설정한 캠퍼스") Campus campus,
            ToolContext context
    ) {
        // 동아리는 다른 DB에 있어 챗봇의 트랜잭션을 열지 않는다.
        return ChatTools.run(context, "동아리를 찾고 있어요", session -> {
            CampusKeyword target = CampusKeyword.of(keyword, campus, session);
            List<Campus> campuses = target.campuses();
            List<String> words = toClubWords(target.text());
            List<Club> all = clubRepository.findAll()
                    .stream()
                    .filter(club -> club.getCampus() != null && StringUtils.hasText(club.getName()))
                    .sorted(Comparator.comparing(Club::getCampus)
                            .thenComparing(Club::getCategory, Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(Club::getName))
                    .toList();
            List<Club> inCampus = all.stream().filter(club -> campuses.contains(campusOf(club))).toList();
            if (words.isEmpty()) {
                return toClubs(inCampus, "질문에 맞는 동아리만 고른다. 많으면 분야별로 이름을 몇 개만 말하고 더 있다고 알린다.", session);
            }
            List<Club> matched = search(inCampus, words);
            if (!matched.isEmpty()) {
                return toClubs(matched, null, session);
            }
            List<Club> elsewhere = search(all, words);
            return elsewhere.isEmpty()
                    ? toClubs(inCampus, "이 검색어와 맞는 동아리는 없어 " + campuses.get(0).getName() + " 동아리를 모두 찾았다. "
                    + "활동이 비슷한 동아리가 있으면 비슷한 동아리라고 밝힌다. 없으면 앱에서 찾지 못했다고 말하고, "
                    + "답변 아래에 동아리 화면이 나오지 않으므로 앱의 동아리 메뉴에서 전체 목록을 볼 수 있다고 안내한다.", session)
                    : toClubs(elsewhere, campuses.get(0).getName() + "에서는 찾지 못해 다른 캠퍼스에서 찾았다. "
                    + "다른 캠퍼스라고 먼저 밝힌다.", session);
        });
    }

    private PlaceItem toPlaceItem(Found found, boolean isDetailed) {
        CampusPlaceResponse place = found.place();
        List<String> matched = found.matched().stream().map(this::describeFacility).toList();
        return new PlaceItem(CampusPlaceFinder.campusOf(place).getName(), place.name(),
                place.keywords().isEmpty() ? null : place.keywords(),
                matched.isEmpty() ? null : matched,
                found.isPlaceMatched() && isDetailed ? groupByFloor(place.facilities()) : null);
    }

    private Map<String, List<String>> groupByFloor(List<Facility> facilities) {
        return facilities.stream().collect(Collectors.groupingBy(facility -> describeFloor(facility.floor()),
                LinkedHashMap::new, Collectors.mapping(Facility::name, Collectors.toList())));
    }

    private String describeFacility(Facility facility) {
        return describeFloor(facility.floor()) + " " + facility.name();
    }

    private String describeFloor(Integer floor) {
        if (floor == null) {
            return "층 모름";
        }
        return floor < 0 ? "지하 " + -floor + "층" : floor + "층";
    }

    /** 증명서 안내처럼 방법을 알려 주는 항목은 제목 대신 '재학증명서', '무인발급기'라고만 말해도 보여 준다. */
    private Stream<NamedSource> toNamedSources(WebsiteResponse website) {
        ChatSource source = ChatSource.website(website);
        Stream<String> keywords = website.notice() == null ? Stream.empty() : website.keywords().stream()
                .filter(keyword -> keyword.length() >= MIN_KEYWORD_LENGTH);
        return Stream.concat(Stream.of(website.title()), keywords).map(name -> new NamedSource(name, source));
    }

    private WebsiteItem toWebsiteItem(WebsiteResponse website) {
        return new WebsiteItem(website.title(), website.description(), website.keywords(),
                website.campus() == null ? null : Campus.valueOf(website.campus().toUpperCase(Locale.ROOT)).getName(),
                website.notice() == null ? null : describeNotice(website.notice()));
    }

    private List<String> describeNotice(WebsiteNotice notice) {
        Stream<String> items = notice.items() == null ? Stream.empty()
                : notice.items().stream().map(item -> item.label() + ": " + item.detail());
        Stream<String> kiosks = notice.campusKiosk() == null ? Stream.empty()
                : notice.campusKiosk().entrySet().stream()
                .map(kiosk -> Campus.valueOf(kiosk.getKey().toUpperCase(Locale.ROOT)).getName()
                        + " 무인발급기 (무료): " + kiosk.getValue());
        return Stream.of(items, kiosks, Stream.of(notice.description()))
                .flatMap(stream -> stream)
                .filter(Objects::nonNull)
                .toList();
    }

    private Object toClubs(List<Club> clubs, String notice, ChatToolSession session) {
        session.suggestNamedSources(clubs.stream()
                .map(club -> new NamedSource(club.getName(), ChatSource.club(club, campusOf(club))))
                .toList());
        if (clubs.isEmpty()) {
            return new Notice("앱에 등록된 동아리가 없다. 학교에 동아리가 없다는 뜻은 아니다.");
        }
        boolean isDetailed = clubs.size() <= MAX_DETAILED_CLUBS;
        return new Clubs(notice == null ? CLUB_NOTICE : notice + " " + CLUB_NOTICE, countClubs(clubs), clubs.stream()
                .map(club -> new ClubItem(club.getName(), campusOf(club).getName(),
                        club.getCategory() == null ? null : club.getCategory().getName(), club.getTag(),
                        isDetailed && StringUtils.hasText(club.getIntroduction())
                                ? PersonalInfoMasker.mask(club.getIntroduction()) : null))
                .toList());
    }

    /** AI가 목록을 직접 세면 틀리므로 전체, 캠퍼스별, 분야별 수를 세어 준다. */
    private Map<String, Long> countClubs(List<Club> clubs) {
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("전체", (long) clubs.size());
        clubs.forEach(club -> counts.merge(campusOf(club).getName(), 1L, Long::sum));
        clubs.stream()
                .filter(club -> club.getCategory() != null)
                .forEach(club -> counts.merge(club.getCategory().getName(), 1L, Long::sum));
        return counts;
    }

    /** '밴드 동아리'에서 '밴드'만 남긴다. '동아리'뿐이면 비어 있어 모두 찾는다. */
    private List<String> toClubWords(String keyword) {
        return Arrays.stream(keyword.split("[\\s,]+"))
                .map(word -> NamedSourceFinder.normalize(word.replaceAll("동아리$", "")))
                .filter(StringUtils::hasText)
                .toList();
    }

    private List<Club> search(List<Club> clubs, List<String> words) {
        // 소개에만 나오는 말로 엉뚱한 동아리를 찾지 않도록 이름과 활동을 먼저 본다.
        List<Club> found = filter(clubs, words, club -> Stream.of(club.getName(), club.getTag(),
                club.getCategory() == null ? null : club.getCategory().getName()));
        return found.isEmpty() ? filter(clubs, words, club -> Stream.of(club.getName(), club.getTag(),
                club.getIntroduction())) : found;
    }

    private List<Club> filter(List<Club> clubs, List<String> words,
                              Function<Club, Stream<String>> texts) {
        return clubs.stream()
                .filter(club -> {
                    String text = texts.apply(club)
                            .filter(Objects::nonNull)
                            .map(NamedSourceFinder::normalize)
                            .collect(Collectors.joining(" "));
                    return words.stream().allMatch(text::contains);
                })
                .toList();
    }

    private static Campus campusOf(Club club) {
        return Campus.valueOf(club.getCampus().name());
    }

    record Places(String notice, List<PlaceItem> places) {
    }

    /**
     * @param found 검색어와 맞는 시설
     * @param floors 층별 시설. 건물을 찾았을 때만 있다.
     */
    record PlaceItem(String campus, String name, List<String> otherNames, List<String> found,
                     Map<String, List<String>> floors) {
    }

    record Websites(String notice, List<WebsiteItem> websites) {
    }

    record WebsiteItem(String title, String description, List<String> keywords, String campus, List<String> howTo) {
    }

    /**
     * @param counts clubs에 담긴 동아리의 전체, 캠퍼스별, 분야별 수
     */
    record Clubs(String notice, Map<String, Long> counts, List<ClubItem> clubs) {
    }

    record ClubItem(String name, String campus, String category, String activity, String introduction) {
    }
}
