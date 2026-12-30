package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.ShuttleType;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.service.chat.AnnouncementFinder.Scope;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 앱 시간표에는 방학 운행 여부가 없어, 학교가 올린 운행 공지에서 지금 운행하는지 찾는다.
 * 원문을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 없이 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ShuttleOperationFinder {

    /** 한 학기 동안 새 공지가 없어도 개강 때 올라온 운행 안내를 찾는 기간 */
    private static final int SEARCH_DAYS = 180;
    private static final int MAX_NOTICES = 2;
    private static final int MAX_CONTENT_LENGTH = 1_500;
    private static final String END_WORD = "종료";
    /** 운행 여부와 관계없는 공지 */
    private static final List<String> UNRELATED_WORDS = List.of("설문", "모집");
    private static final String OPENING_WORD = "개강";
    /** 계절학기 개강은 셔틀 운행과 관계없다. */
    private static final Pattern SEMESTER_OPENING = Pattern.compile("[12]학기\\s*개강");
    /** 제목이나 종료 노선에 이 말이 있으면 일부 노선만 끝난 것으로 본다. */
    private static final Pattern ROUTE = Pattern.compile(
            "노선|구간|호차|일부|방면|→|유성|세종|대전|청주|천안|공주(?!대)|예산|신창");
    private static final Pattern ALL_ROUTES = Pattern.compile("^전\\s*(노선|구간)|전체|모든");
    private static final Pattern ENDED_ROUTES = Pattern.compile("종료\\s*노선[^:\\n]{0,15}:\\s*([^\\n]{1,50})");
    private static final Pattern PHONE = Pattern.compile("\\d{2,4}-\\d{3,4}-\\d{4}");
    private static final Pattern END_DATE = Pattern.compile(
            "종료일\\s*:?\\s*(\\d{4})\\s*[.년]\\s*(\\d{1,2})\\s*[.월]\\s*(\\d{1,2})(?!\\s*\\d)");

    private final AnnouncementFinder announcementFinder;
    private final AnnouncementContentReader contentReader;
    private final AcademicCalendarRepository academicCalendarRepository;
    private final Clock clock;

    Operation find(ShuttleType type, Duration timeLimit) {
        Reader reader = new Reader(System.nanoTime() + timeLimit.toNanos());
        LocalDate today = LocalDate.now(clock);
        String keyword = type == ShuttleType.CIRCULAR_BUS ? "순환버스" : "등교버스";
        // 종료 공지 뒤에 다른 공지가 많이 올라와도 놓치지 않도록 종료 공지를 따로 찾는다.
        Optional<Found> end = findAnnouncements(keyword + " " + END_WORD, keyword, today).stream()
                .filter(announcement -> announcement.getAnnouncementTitle().contains(END_WORD))
                .flatMap(announcement -> reader.read(announcement).stream())
                .filter(found -> !found.isPartialEnd())
                .findFirst();
        // 종료 공지보다 오래된 공지는 지난 운행의 것이다.
        List<Announcement> newer = findAnnouncements(keyword, keyword, today).stream()
                .takeWhile(announcement -> end.isEmpty()
                        || !announcement.getId().equals(end.get().announcement().getId()))
                .toList();
        if (end.isEmpty()) {
            return toRunning(type, readNotices(newer, MAX_NOTICES, reader));
        }

        LocalDate endDate = findEndDate(end.get().content());
        LocalDate postedDate = end.get().announcement().getAnnouncementDate();
        LocalDate openingDate = findOpeningDate(endDate == null ? postedDate : endDate);
        if (!newer.isEmpty() && openingDate != null && !openingDate.isAfter(today)) {
            List<Found> notices = readNotices(newer, MAX_NOTICES, reader);
            if (!notices.isEmpty()) {
                return toRunning(type, notices);
            }
        }
        return toEnding(type, end.get(), endDate, readNotices(newer, MAX_NOTICES - 1, reader), openingDate, today);
    }

    static String nameOf(ShuttleType type) {
        return type == ShuttleType.CIRCULAR_BUS ? "순환버스" : "무료등교버스";
    }

    private List<Announcement> findAnnouncements(String query, String busName, LocalDate today) {
        return announcementFinder.find(query, new Scope(Campus.ALL, null, List.of(), false, today.minusDays(SEARCH_DAYS)))
                .announcements()
                .stream()
                .filter(announcement -> announcement.getAnnouncementTitle().replaceAll("\\s+", "").contains(busName))
                .filter(announcement -> UNRELATED_WORDS.stream()
                        .noneMatch(announcement.getAnnouncementTitle()::contains))
                .toList();
    }

    /** 일부 노선의 종료 공지는 다른 공지에 밀려나지 않게 먼저 고른다. */
    private List<Found> readNotices(List<Announcement> announcements, int limit, Reader reader) {
        return announcements.stream()
                .sorted(Comparator.comparing(announcement -> !announcement.getAnnouncementTitle().contains(END_WORD)))
                .flatMap(announcement -> reader.read(announcement).stream())
                .limit(limit)
                .sorted(Comparator.comparing(found -> found.announcement().getAnnouncementDate(), Comparator.reverseOrder()))
                .toList();
    }

    /** 새 운행 안내는 개강 전에 올라오므로, 운행이 끝난 뒤 처음 개강하는 날까지는 운행하지 않는 것으로 본다. */
    private LocalDate findOpeningDate(LocalDate endDate) {
        return academicCalendarRepository.findByContentsContaining(OPENING_WORD)
                .stream()
                .filter(calendar -> SEMESTER_OPENING.matcher(calendar.getContents()).find())
                .map(AcademicCalendar::getStartDate)
                .filter(date -> date.isAfter(endDate))
                .min(Comparator.naturalOrder())
                .orElse(null);
    }

    private Operation toRunning(ShuttleType type, List<Found> found) {
        List<OperationNotice> notices = found.stream().map(Found::toNotice).toList();
        if (found.isEmpty()) {
            return new Operation(nameOf(type), "운행 공지를 찾지 못해 지금 운행하는지 알 수 없다. 운행한다고 단정하지 말고, "
                    + "학기 중 시간표이며 방학에는 운행하지 않을 수 있다고 안내한다.", notices, true, null, null);
        }
        if (found.stream().anyMatch(Found::isPartialEnd)) {
            return new Operation(nameOf(type), "일부 노선만 운행이 끝난다는 공지가 있다. 그 공지에 적힌 노선만 종료일 뒤에 운행하지 않으며, "
                    + "그 노선의 nextDeparture는 말하지 않는다. 다른 노선까지 끝났다고 말하지 않는다.", notices, true, null, null);
        }
        return new Operation(nameOf(type), "운행이 끝났다는 공지는 없다. notices에 적힌 운행 기간과 변경 내용을 시간표보다 먼저 따른다.",
                notices, true, null, null);
    }

    private Operation toEnding(ShuttleType type, Found end, LocalDate endDate, List<Found> newer,
                               LocalDate openingDate, LocalDate today) {
        List<OperationNotice> notices = Stream.concat(newer.stream(), Stream.of(end)).map(Found::toNotice).toList();
        String status;
        if (endDate == null) {
            status = "운행 종료 공지가 올라왔다. notices에 적힌 종료일이 지났으면 지금은 운행하지 않는다. "
                    + "종료일을 알 수 없으면 운행한다고 단정하지 않는다.";
        } else if (endDate.isBefore(today)) {
            status = ChatTools.formatDate(endDate)
                    + "까지 운행하고 끝났다. 지금은 운행하지 않는다. 끝났다는 것과 다시 운행하는 시기를 먼저 말한다.";
        } else {
            status = ChatTools.formatDate(endDate) + "까지만 운행한다. 그 뒤의 날짜에는 운행하지 않는다.";
        }
        if (!newer.isEmpty()) {
            status += " 종료 공지 뒤에 새 공지가 올라왔다. 새 공지에 운행 시작일이 있으면 그날부터 운행한다. "
                    + (openingDate == null ? "시작일이 없으면 search_schedules로 개강일을 확인한다."
                    : "시작일이 없으면 개강일인 " + ChatTools.formatDate(openingDate) + " 전에는 운행한다고 말하지 않는다.");
        }
        return new Operation(nameOf(type), status, notices, endDate != null, endDate, end.announcement());
    }

    static LocalDate findEndDate(String content) {
        Matcher matcher = END_DATE.matcher(content == null ? "" : content);
        if (!matcher.find()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)));
        } catch (DateTimeException exception) {
            return null;
        }
    }

    /** 제한 시간 안에서 원문을 읽는다. 같은 공지는 한 번만 읽는다. */
    @RequiredArgsConstructor
    private class Reader {

        private final long deadline;
        private final Map<String, Optional<Found>> results = new HashMap<>();

        /** @return 학교가 지운 공지면 빈 값 */
        Optional<Found> read(Announcement announcement) {
            return results.computeIfAbsent(announcement.getId(), ignored -> {
                Optional<AnnouncementContent> content = readContent(announcement);
                return content.filter(AnnouncementContent::isDeleted).isPresent() ? Optional.empty()
                        : Optional.of(new Found(announcement, content.map(AnnouncementContent::getContent)
                        .filter(StringUtils::hasText)
                        .orElse(null)));
            });
        }

        private Optional<AnnouncementContent> readContent(Announcement announcement) {
            Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
            if (remaining.isNegative() || remaining.isZero()) {
                return Optional.empty();
            }
            try {
                return contentReader.read(announcement, remaining);
            } catch (RuntimeException exception) {
                log.warn("[ShuttleOperationFinder] 운행 공지 읽기 실패. announcementId: {}", announcement.getId(), exception);
                return Optional.empty();
            }
        }
    }

    private record Found(Announcement announcement, String content) {

        /** 본문에 종료 노선이 적혀 있으면 제목보다 먼저 따른다. */
        boolean isPartialEnd() {
            String title = announcement.getAnnouncementTitle();
            if (!title.contains(END_WORD)) {
                return false;
            }
            Matcher matcher = ENDED_ROUTES.matcher(content == null ? "" : content);
            String routes = matcher.find() ? matcher.group(1).strip() : "";
            if (ALL_ROUTES.matcher(routes).find()) {
                return false;
            }
            return ROUTE.matcher(routes).find()
                    || !ALL_ROUTES.matcher(title).find() && ROUTE.matcher(title).find();
        }

        OperationNotice toNotice() {
            String text = content == null ? "본문을 읽지 못했다."
                    : content.substring(0, Math.min(content.length(), MAX_CONTENT_LENGTH));
            return new OperationNotice(announcement.getAnnouncementTitle(),
                    ChatTools.formatDate(announcement.getAnnouncementDate()),
                    PHONE.matcher(text).find() ? text : text + "\n(문의처 없음. 이 버스의 문의 전화번호는 말하지 않는다.)");
        }
    }

    /**
     * @param isDepartureKnown 시간표로 계산한 다음 출발 시각을 보내도 되는지 여부
     * @param endDate 운행하는 마지막 날. 알 수 없으면 null
     * @param endAnnouncement 출처로 보여 줄 종료 공지. 없으면 null
     */
    record Operation(String bus, String status, List<OperationNotice> notices, boolean isDepartureKnown,
                     LocalDate endDate, Announcement endAnnouncement) {

        boolean canDepart(LocalDate date) {
            return isDepartureKnown && (endDate == null || !date.isAfter(endDate));
        }
    }

    record OperationNotice(String title, String postedDate, String content) {
    }
}
