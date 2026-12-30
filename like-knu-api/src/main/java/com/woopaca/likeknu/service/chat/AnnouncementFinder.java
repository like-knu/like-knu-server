package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.DepartmentRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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
    private static final int MAX_DELETED_RESULTS = 3;
    private static final Sort LATEST = Sort.by(Order.desc("announcementDate"), Order.desc("collectedAt"));

    /** 제목에 거의 항상 있거나 아예 없어서 찾는 데 도움이 되지 않는 말 */
    private static final Set<String> IGNORED_WORDS = Set.of("공지", "공지사항", "안내", "관련", "최근", "최신");
    /** 진행 중인 것을 찾을 때는 "신청"으로 물어도 제목에는 "모집"이나 "선발"로 적혀 있을 수 있다. */
    private static final Set<String> IGNORED_ONGOING_WORDS = Set.of(
            "신청", "모집", "접수", "선발", "참가", "참여", "진행", "진행중", "가능", "기간");
    private static final String SCHOLARSHIP_STUDENT = "장학생";
    private static final List<String> SCHOLARSHIP = List.of("장학금", SCHOLARSHIP_STUDENT);
    private static final List<String> RESULT_WORDS = List.of("결과", "수상자", "당첨", "합격자");
    /** "수시합격자 입실신청"처럼 결과를 뜻하는 말 뒤에 나오면 끝난 일이 아니다. */
    private static final List<String> NEXT_STEP_WORDS = List.of("신청", "모집", "개최");
    /** 학생이 쓰는 말과 공지 제목의 말이 다른 경우 */
    private static final Map<String, List<String>> SYNONYMS = Map.ofEntries(
            Map.entry("기숙사", List.of("기숙사", "생활관")),
            Map.entry("생활관", List.of("생활관", "기숙사")),
            Map.entry("입사", List.of("입사", "입실")),
            Map.entry("퇴사", List.of("퇴사", "퇴실")),
            Map.entry("재학생", List.of("재학생", "재적생")),
            Map.entry("재적생", List.of("재적생", "재학생")),
            Map.entry("알바", List.of("알바", "아르바이트", "근로")),
            Map.entry("아르바이트", List.of("아르바이트", "알바", "근로")),
            Map.entry("공모전", List.of("공모전", "경진대회")),
            Map.entry("장학금", SCHOLARSHIP),
            Map.entry("국장", List.of("국가장학금")),
            Map.entry("계절학기", List.of("계절학기", "계절수업")),
            Map.entry("계절수업", List.of("계절수업", "계절학기")));

    private static final String FESTIVAL = "축제";
    private static final String UNIVERSITY_FESTIVAL = "대동제";
    /** "축제"와 함께 써도 학교 축제를 뜻하는 말. "생활관 축제"처럼 다른 말이 있으면 대동제를 찾지 않는다. */
    private static final Pattern UNIVERSITY_FESTIVAL_WORD = Pattern.compile(
            "우리|(우리)?학교|교내|대학교?|(국립)?공주대(학교)?|\\d+(년도?|학년도)?|올해|이번|행사|일정|날짜|기간|언제|라인업");
    private static final Set<String> SEASONS = Set.of("봄", "가을");

    private final AnnouncementRepository announcementRepository;
    private final DepartmentRepository departmentRepository;
    private final Clock clock;

    /** 쉼표로 나눈 주제는 따로 찾아 번갈아 고른다. 공지가 많은 주제가 다른 주제를 밀어내지 않게 한다. */
    Found find(String keyword, Scope scope) {
        List<Found> topics = Arrays.stream(keyword == null ? new String[0] : keyword.split(","))
                .flatMap(AnnouncementFinder::withUniversityFestival)
                .map(topic -> toWords(topic, scope.since() != null))
                .filter(words -> !words.isEmpty())
                .distinct()
                .map(words -> findTopic(words, scope))
                .toList();
        if (topics.isEmpty()) {
            return findTopic(List.of(), scope);
        }
        if (topics.size() == 1) {
            return topics.get(0);
        }
        List<Announcement> found = IntStream.range(0, scope.limit())
                .boxed()
                .flatMap(i -> topics.stream()
                        .filter(topic -> i < topic.announcements().size())
                        .map(topic -> topic.announcements().get(i)))
                .distinct()
                .limit(scope.limit())
                .sorted(Comparator.comparing(Announcement::getAnnouncementDate, Comparator.reverseOrder()))
                .toList();
        return new Found(found, topics.stream().anyMatch(Found::isPartial));
    }

    /** 물어본 공지가 지워져 검색되지 않을 때 이유를 알려 줄 수 있도록 지워진 공지를 찾는다. */
    List<Announcement> findDeleted(String keyword, Scope scope) {
        return Arrays.stream(keyword == null ? new String[0] : keyword.split(","))
                .map(topic -> toWords(topic, scope.since() != null))
                .filter(words -> !words.isEmpty())
                .distinct()
                .flatMap(words -> findLatest(words.stream()
                        .map(AnnouncementFinder::titleContains)
                        .reduce(inScope(scope).and(isDeleted()), Specification::and), MAX_DELETED_RESULTS).stream())
                .distinct()
                .toList();
    }

    private Found findTopic(List<List<String>> words, Scope scope) {
        Specification<Announcement> scoped = inScope(scope).and(Specification.not(isDeleted()));
        Specification<Announcement> allWords = words.stream()
                .map(AnnouncementFinder::titleContains)
                .reduce(scoped, Specification::and);
        List<Announcement> found = findLatest(allWords, scope.limit());
        List<Announcement> recent = findRecentByCoreWords(words, found, scoped, scope);
        if (!recent.isEmpty()) {
            return new Found(Stream.concat(recent.stream(), found.stream()).limit(scope.limit()).toList(), true);
        }
        if (!found.isEmpty() || words.size() < 2) {
            return new Found(found, false);
        }
        return new Found(findPartial(words, scoped, scope.limit()), true);
    }

    /** "교직 신청"으로 지난 공지만 나올 때, 제목에 "선발"로 적힌 올해 공지를 놓치지 않게 "신청" 같은 말을 빼고 찾는다. */
    private List<Announcement> findRecentByCoreWords(List<List<String>> words, List<Announcement> found,
                                                     Specification<Announcement> scoped, Scope scope) {
        LocalDate oldest = LocalDate.now(clock).minusDays(ChatTools.OLD_DAYS);
        List<List<String>> coreWords = words.stream()
                .filter(word -> word.stream().noneMatch(IGNORED_ONGOING_WORDS::contains))
                .toList();
        if (found.isEmpty() || coreWords.isEmpty() || coreWords.size() == words.size()
                || found.stream().anyMatch(item -> !item.getAnnouncementDate().isBefore(oldest))) {
            return List.of();
        }
        Specification<Announcement> recent = scoped.and((announcement, query, builder) ->
                builder.greaterThanOrEqualTo(announcement.get("announcementDate"), oldest));
        return findLatest(coreWords.stream()
                .map(AnnouncementFinder::titleContains)
                .reduce(recent, Specification::and), scope.limit() - 1);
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

    /** 질문에 정식 이름이 그대로 적힌 학과를 찾는다. "관광경영학과"를 "경영학과"로 보지 않게 더 긴 이름을 고른다. */
    Optional<Department> findMentionedDepartment(String question) {
        String text = withoutSpaces(question);
        List<Department> mentioned = departmentRepository.findAllByOrderByDisplayOrderAscIdAsc()
                .stream()
                .filter(department -> text.contains(withoutSpaces(department.getName())))
                .toList();
        List<Department> longest = mentioned.stream()
                .filter(department -> mentioned.stream().noneMatch(other -> !other.equals(department)
                        && withoutSpaces(other.getName()).contains(withoutSpaces(department.getName()))))
                .toList();
        return longest.size() == 1 ? Optional.of(longest.get(0)) : Optional.empty();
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

    /** 다른 지역의 축제 소식이 많아 비슷한 말로 묶으면 대동제가 밀려난다. 학교 축제를 물으면 대동제를 따로 찾는다. */
    private static Stream<String> withUniversityFestival(String topic) {
        if (!topic.contains(FESTIVAL)) {
            return Stream.of(topic);
        }
        List<String> others = Arrays.stream(topic.replace(FESTIVAL, " ").strip().split("\\s+"))
                .filter(word -> !word.isEmpty() && !IGNORED_WORDS.contains(word))
                .filter(word -> !UNIVERSITY_FESTIVAL_WORD.matcher(word).matches())
                .toList();
        if (!SEASONS.containsAll(others)) {
            return Stream.of(topic);
        }
        return Stream.of(UNIVERSITY_FESTIVAL, String.join(" ", others) + " " + FESTIVAL);
    }

    private List<List<String>> toWords(String keyword, boolean isOngoing) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        return Arrays.stream(keyword.strip().toLowerCase(Locale.ROOT).split("\\s+"))
                .filter(word -> !IGNORED_WORDS.contains(word))
                .filter(word -> !isOngoing || !IGNORED_ONGOING_WORDS.contains(word))
                .distinct()
                .map(word -> SYNONYMS.getOrDefault(word, List.of(word)))
                .toList();
    }

    private static Specification<Announcement> titleContains(List<String> synonyms) {
        return (announcement, query, builder) -> {
            Expression<String> title = builder.lower(
                    builder.replace(announcement.get("announcementTitle"), " ", ""));
            return builder.or(synonyms.stream()
                    .map(word -> {
                        Predicate contains = builder.greaterThan(builder.locate(title, word), 0);
                        // 수가 많은 "근로 장학생 모집"이 다른 장학금을 밀어내지 않게 한다. 근로는 따로 찾는다.
                        return synonyms.equals(SCHOLARSHIP) && word.equals(SCHOLARSHIP_STUDENT)
                                ? builder.and(contains, builder.equal(builder.locate(title, "근로"), 0)) : contains;
                    })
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
                conditions.add(department.in(scope.departmentIds()));
                return builder.and(conditions);
            }
            conditions.add(scope.departmentIds().isEmpty()
                    ? builder.isNull(department)
                    : builder.or(builder.isNull(department), department.in(scope.departmentIds())));
            if (scope.campus() != Campus.ALL) {
                conditions.add(announcement.get("campus").in(scope.campus(), Campus.ALL));
            }
            if (scope.category() != null) {
                conditions.add(builder.equal(announcement.get("category"), scope.category()));
            }
            return builder.and(conditions);
        };
    }

    /** 학교가 글을 되살렸거나 잘못 판정했을 수 있어, 오래된 표시는 쓰지 않고 다시 확인하게 한다. */
    private static Specification<Announcement> isDeleted() {
        return (announcement, query, builder) -> {
            Subquery<String> deleted = query.subquery(String.class);
            Root<AnnouncementContent> content = deleted.from(AnnouncementContent.class);
            deleted.select(content.get("announcementId"))
                    .where(builder.equal(content.get("announcementId"), announcement.get("id")),
                            builder.isTrue(content.get("deleted")),
                            builder.greaterThan(content.get("fetchedAt"),
                                    LocalDateTime.now().minus(AnnouncementContentReader.MAX_AGE)));
            return builder.exists(deleted);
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
     * @param departmentIds 함께 찾을 학과. 다른 학과의 공지는 찾지 않는다. 없으면 빈 목록
     * @param onlyDepartment 이 학과들의 공지만 찾는지 여부
     * @param since 진행 중인 것을 찾을 때, 이날부터 올라온 공지만 찾고 결과 발표는 뺀다. 모두 찾으면 null
     */
    record Scope(Campus campus, Category category, List<Long> departmentIds, boolean onlyDepartment, LocalDate since) {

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
