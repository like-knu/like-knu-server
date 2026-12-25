package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.DepartmentRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 챗봇용 공지 검색. 띄어쓰기를 무시하고, 모든 단어가 맞는 공지가 없으면 일부만 맞는 공지를 찾는다.
 */
@Component
@RequiredArgsConstructor
class AnnouncementFinder {

    static final int MAX_RESULTS = 8;
    /** 끝난 공지가 섞여 있으므로 더 많이 살펴본다. */
    static final int MAX_ONGOING_RESULTS = 15;
    /** 일부만 맞는 공지를 고를 때 단어마다 살펴볼 최신 공지 수 */
    private static final int CANDIDATES_PER_WORD = 100;
    private static final Sort LATEST = Sort.by(Order.desc("announcementDate"), Order.desc("collectedAt"));

    /** 제목에 거의 항상 있거나 아예 없어서 찾는 데 도움이 되지 않는 말 */
    private static final Set<String> IGNORED_WORDS = Set.of("공지", "공지사항", "안내", "관련", "최근", "최신");
    private static final List<String> RESULT_WORDS = List.of("결과", "수상자", "당첨", "합격자");
    /** "수시합격자 입실신청"처럼 결과를 뜻하는 말 뒤에 나오면 끝난 일이 아니다. */
    private static final List<String> NEXT_STEP_WORDS = List.of("신청", "모집", "개최");
    /** 학생이 쓰는 말과 공지 제목의 말이 다른 경우 */
    private static final Map<String, List<String>> SYNONYMS = Map.of(
            "기숙사", List.of("기숙사", "생활관"),
            "생활관", List.of("생활관", "기숙사"),
            "입사", List.of("입사", "입실"),
            "퇴사", List.of("퇴사", "퇴실"),
            "알바", List.of("알바", "아르바이트", "근로"),
            "아르바이트", List.of("아르바이트", "알바", "근로"),
            "공모전", List.of("공모전", "경진대회"),
            "국장", List.of("국가장학금"),
            "계절학기", List.of("계절학기", "계절수업"),
            "계절수업", List.of("계절수업", "계절학기"));

    private final AnnouncementRepository announcementRepository;
    private final DepartmentRepository departmentRepository;

    Found find(String keyword, Scope scope) {
        List<List<String>> words = toWords(keyword);
        Specification<Announcement> scoped = inScope(scope);
        Specification<Announcement> allWords = words.stream()
                .map(AnnouncementFinder::titleContains)
                .reduce(scoped, Specification::and);
        List<Announcement> found = findLatest(allWords, scope.limit());
        if (!found.isEmpty() || words.size() < 2) {
            return new Found(found, false);
        }
        return new Found(findPartial(words, scoped, scope.limit()), true);
    }

    /** "컴퓨터공학"이나 "컴퓨터공학부"처럼 정확하지 않은 이름으로도 찾는다. 여러 학과와 맞으면 모두 돌려준다. */
    List<Department> findDepartments(String name) {
        String target = withoutSpaces(name);
        List<Department> departments = departmentRepository.findAllByOrderByDisplayOrderAscIdAsc();
        List<Department> exact = departments.stream()
                .filter(department -> withoutSpaces(department.getName()).equals(target))
                .toList();
        if (!exact.isEmpty()) {
            return exact;
        }
        String stem = target.replaceFirst("(학과|학부|전공|과|부)$", "");
        return stem.isEmpty() ? List.of() : departments.stream()
                .filter(department -> withoutSpaces(department.getName()).contains(stem))
                .toList();
    }

    private List<Announcement> findPartial(List<List<String>> words, Specification<Announcement> scoped, int limit) {
        Map<Announcement, Double> scores = new LinkedHashMap<>();
        words.forEach(word -> {
            List<Announcement> matched = findLatest(scoped.and(titleContains(word)), CANDIDATES_PER_WORD);
            // "신청"처럼 흔한 단어가 핵심 단어를 가리지 않게 드문 단어일수록 높게 친다.
            matched.forEach(announcement -> scores.merge(announcement, 1.0 / matched.size(), Double::sum));
        });
        return scores.entrySet()
                .stream()
                .sorted(Map.Entry.<Announcement, Double>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(entry -> entry.getKey().getAnnouncementDate(), Comparator.reverseOrder()))
                .map(Map.Entry::getKey)
                .limit(limit)
                .toList();
    }

    private List<Announcement> findLatest(Specification<Announcement> condition, int limit) {
        return announcementRepository.findBy(condition, query -> query.sortBy(LATEST).limit(limit).all());
    }

    private List<List<String>> toWords(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        return Arrays.stream(keyword.strip().toLowerCase(Locale.ROOT).split("[\\s,]+"))
                .filter(word -> !IGNORED_WORDS.contains(word))
                .distinct()
                .map(word -> SYNONYMS.getOrDefault(word, List.of(word)))
                .toList();
    }

    private static Specification<Announcement> titleContains(List<String> synonyms) {
        return (announcement, query, builder) -> {
            Expression<String> title = builder.lower(
                    builder.replace(announcement.get("announcementTitle"), " ", ""));
            return builder.or(synonyms.stream()
                    .map(word -> builder.greaterThan(builder.locate(title, word), 0))
                    .toList());
        };
    }

    private static Specification<Announcement> inScope(Scope scope) {
        return (announcement, query, builder) -> {
            var department = announcement.get("department").get("id");
            List<Predicate> conditions = new ArrayList<>();
            if (scope.since() != null) {
                conditions.add(builder.greaterThanOrEqualTo(announcement.get("announcementDate"), scope.since()));
                conditions.add(builder.not(isResult(announcement.get("announcementTitle"), builder)));
            }
            if (scope.onlyDepartment()) {
                conditions.add(builder.equal(department, scope.departmentId()));
                return builder.and(conditions);
            }
            conditions.add(scope.departmentId() == null
                    ? builder.isNull(department)
                    : builder.or(builder.isNull(department), builder.equal(department, scope.departmentId())));
            if (scope.campus() != Campus.ALL) {
                conditions.add(announcement.get("campus").in(scope.campus(), Campus.ALL));
            }
            if (scope.category() != null) {
                conditions.add(builder.equal(announcement.get("category"), scope.category()));
            }
            return builder.and(conditions);
        };
    }

    /** 수상자 발표처럼 이미 끝난 일을 알리는 공지 */
    private static Predicate isResult(Expression<String> title, CriteriaBuilder builder) {
        List<Predicate> conditions = new ArrayList<>();
        RESULT_WORDS.forEach(word -> {
            List<Predicate> isFinished = new ArrayList<>(List.of(builder.like(title, "%" + word + "%")));
            NEXT_STEP_WORDS.forEach(next -> isFinished.add(builder.notLike(title, "%" + word + "%" + next + "%")));
            conditions.add(builder.and(isFinished));
        });
        conditions.add(builder.like(title, "%발표"));
        return builder.or(conditions);
    }

    private static String withoutSpaces(String value) {
        return value.replaceAll("\\s+", "");
    }

    /**
     * 찾을 범위
     *
     * @param category 게시판. 전체에서 찾으면 null
     * @param departmentId 함께 찾을 학과. 다른 학과의 공지는 찾지 않는다. 고른 학과가 없으면 null
     * @param onlyDepartment 이 학과의 공지만 찾는지 여부
     * @param since 진행 중인 것을 찾을 때, 이날부터 올라온 공지만 찾고 결과 발표는 뺀다. 모두 찾으면 null
     */
    record Scope(Campus campus, Category category, Long departmentId, boolean onlyDepartment, LocalDate since) {

        int limit() {
            return since == null ? MAX_RESULTS : MAX_ONGOING_RESULTS;
        }
    }

    /**
     * @param isPartial 검색어의 일부만 맞는 결과인지 여부
     */
    record Found(List<Announcement> announcements, boolean isPartial) {
    }
}
