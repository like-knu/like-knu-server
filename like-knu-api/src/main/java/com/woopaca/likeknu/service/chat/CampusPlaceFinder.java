package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse.Facility;
import com.woopaca.likeknu.service.CampusPlaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 챗봇용 장소 검색. 건물 이름과 별칭, 건물 안의 시설 이름으로 찾는다.
 */
@Component
@RequiredArgsConstructor
class CampusPlaceFinder {

    private static final Set<String> IGNORED_WORDS = Set.of(
            "위치", "어디", "건물", "캠퍼스", "학교", "교내", "공주대");
    /** '식품공학과'처럼 이름만 적힌 시설도 있어, 찾지 못하면 빼고 다시 찾는 말 */
    private static final Set<String> GENERIC_WORDS = Set.of("사무실", "행정실");
    /** '영어교육과사무실'처럼 이름에 붙여 쓴 사무실 */
    private static final Pattern ATTACHED_OFFICE = Pattern.compile("(.+?)(학과사무실|사무실|행정실)");
    /** 학생이 쓰는 말과 장소 이름이 다른 경우 */
    private static final Map<String, List<String>> SYNONYMS = Map.ofEntries(
            Map.entry("학과사무실", List.of("사무실")),
            Map.entry("과사무실", List.of("사무실")),
            Map.entry("과사", List.of("사무실")),
            Map.entry("매점", List.of("편의점", "매점")),
            Map.entry("보건실", List.of("보건진료")),
            Map.entry("보건소", List.of("보건진료")),
            Map.entry("양호실", List.of("보건진료")),
            Map.entry("은행", List.of("농협")),
            Map.entry("상담소", List.of("상담")),
            Map.entry("상담실", List.of("상담")),
            Map.entry("헬스장", List.of("체력단련")),
            Map.entry("프린트", List.of("복사", "출력")),
            Map.entry("프린터", List.of("복사", "출력")),
            Map.entry("인쇄", List.of("복사", "출력")),
            Map.entry("복사", List.of("복사", "출력")),
            Map.entry("컴퓨터실", List.of("컴퓨터실", "pc실")),
            Map.entry("pc실", List.of("pc실", "컴퓨터실")));
    /** '카페'로 '프린세스'를 찾듯 이름에 종류가 없는 시설도 찾도록 종류를 이름에 더한다. */
    private static final Map<String, String> CATEGORY_NAMES = Map.of(
            "cafeteria", "식당학식", "cafe", "카페", "convenience", "편의점매점", "health", "보건진료");

    private final CampusPlaceService campusPlaceService;

    /** 이름이 같은 장소를 먼저, 이름의 일부나 시설만 맞는 장소를 나중에 돌려준다. */
    List<Found> find(String keyword, List<Campus> campuses) {
        List<List<String>> words = Arrays.stream(keyword.split("[\\s,]+"))
                .map(NamedSourceFinder::normalize)
                .flatMap(CampusPlaceFinder::splitOffice)
                .filter(word -> !word.isEmpty() && !IGNORED_WORDS.contains(word))
                .map(word -> SYNONYMS.getOrDefault(word, List.of(word)))
                .toList();
        List<Found> found = findAll(words, campuses);
        List<List<String>> specific = words.stream()
                .filter(word -> !GENERIC_WORDS.contains(word.get(0)))
                .toList();
        return found.isEmpty() && specific.size() < words.size() ? findAll(specific, campuses) : found;
    }

    private static Stream<String> splitOffice(String word) {
        Matcher matcher = ATTACHED_OFFICE.matcher(word);
        if (SYNONYMS.containsKey(word) || !matcher.matches()) {
            return Stream.of(word);
        }
        return Stream.of(matcher.group(1), matcher.group(2));
    }

    private List<Found> findAll(List<List<String>> words, List<Campus> campuses) {
        if (words.isEmpty()) {
            return List.of();
        }
        return campusPlaceService.getActivePlaces()
                .stream()
                .filter(place -> campuses.contains(campusOf(place)))
                .map(place -> match(place, words))
                .filter(place -> place.isPlaceMatched() || !place.matched().isEmpty())
                .sorted(Comparator.comparing((Found place) -> !place.isSameName(words))
                        .thenComparing(place -> !place.isPlaceMatched()))
                .toList();
    }

    private Found match(CampusPlaceResponse place, List<List<String>> words) {
        List<String> names = namesOf(place);
        List<Facility> matched = place.facilities()
                .stream()
                .filter(facility -> {
                    // '학생회관 편의점'처럼 건물과 시설을 함께 말해도 찾는다.
                    List<String> facilityNames = List.of(NamedSourceFinder.normalize(facility.name())
                            + CATEGORY_NAMES.getOrDefault(facility.category() == null ? "" : facility.category(), ""));
                    return words.stream().anyMatch(word -> contains(facilityNames, word))
                            && words.stream().allMatch(word -> contains(facilityNames, word) || contains(names, word));
                })
                .toList();
        return new Found(place, words.stream().allMatch(word -> contains(names, word)), matched);
    }

    private static boolean contains(List<String> names, List<String> word) {
        return names.stream().anyMatch(name -> word.stream().anyMatch(name::contains));
    }

    private static List<String> namesOf(CampusPlaceResponse place) {
        return Stream.concat(Stream.of(place.name()), place.keywords().stream())
                .map(NamedSourceFinder::normalize)
                .toList();
    }

    static Campus campusOf(CampusPlaceResponse place) {
        return Campus.valueOf(place.campus().toUpperCase(Locale.ROOT));
    }

    /**
     * @param isPlaceMatched 건물 이름이나 별칭이 검색어와 맞는지
     * @param matched 검색어와 맞는 시설
     */
    record Found(CampusPlaceResponse place, boolean isPlaceMatched, List<Facility> matched) {

        private boolean isSameName(List<List<String>> words) {
            String keyword = String.join("", words.stream().map(word -> word.get(0)).toList());
            return namesOf(place).contains(keyword);
        }
    }
}
