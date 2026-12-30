package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.collector.announcement.attachment.AttachmentArchive;
import com.woopaca.likeknu.collector.announcement.attachment.AttachmentTextReader;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementAttachment;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementAttachmentContent;
import com.woopaca.likeknu.repository.AnnouncementAttachmentContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 공지에 붙은 문서와 압축 파일 안에 든 문서의 글자를 읽고 저장해 둔다. 파일을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 없이 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AnnouncementAttachmentReader {

    /** 기숙사 안내처럼 긴 문서도 대부분 들어가는 길이 */
    static final int MAX_LENGTH = 15_000;
    private static final int MAX_FILES = 3;
    private static final int MAX_UNREAD_NAMES = 20;
    /** 답변 하나가 첨부파일을 기다리는 시간 */
    private static final Duration TIME_LIMIT = Duration.ofSeconds(20);
    /** 답변이 기다리지 않게 된 뒤에도 마저 읽어 저장하는 시간 */
    private static final Duration READ_LIMIT = Duration.ofSeconds(60);
    private static final Duration WAIT_LIMIT = Duration.ofSeconds(10);
    /** 합격자나 수상자의 이름과 학번이 적힌 파일은 AI에 보내지 않는다. "신입생(수시합격자) 입실신청 안내문"은 읽는다. */
    private static final Pattern PEOPLE_LIST = Pattern.compile("명단|명부|(?:선발|선정|심사|전형|합격)\\s*결과"
            + "|(?:합격자|수상자|당첨자|선정자|입상자)\\s*(?:공고|발표(?!\\s*일정)|알림|현황|목록|[^가-힣]*\\.\\w+$)");
    private static final Pattern PEOPLE_LIST_TITLE = Pattern.compile(
            "(?:합격|수상|당첨|선정|입상|선발)자(?!\\)|\\s*(?:입실|모집|조사|발표\\s*(?:일정|연기)))"
                    + "|(?:수상|선발|선정|입상)\\s*(?:팀|작)\\s*(?:발표|공지|공고|안내|알림)|추첨\\s*결과");
    private static final Pattern GUIDE = Pattern.compile("안내|공고|계획|일정|요강|모집");
    private static final Pattern FORM = Pattern.compile("서식|양식|신청서|지원서|동의서");
    /** 안내문보다 표나 묶음이 많은 형식. 읽는 파일 수가 정해져 있어 신청서가 아닌 문서를 먼저 읽는다. */
    private static final Pattern DATA = Pattern.compile("(?i)\\.(?:xlsx?|zip)\\s*$");

    private final AnnouncementBodyClient bodyClient;
    private final AttachmentTextReader textReader;
    private final AnnouncementAttachmentContentRepository contentRepository;
    /** 서버 메모리가 작아 내려받은 파일은 셋까지만 들고 있고, 문서는 한 번에 하나씩만 읽는다. */
    private final Semaphore downloading = new Semaphore(3, true);
    private final Semaphore parsing = new Semaphore(1, true);
    /** 새 공지를 여럿이 함께 물어도 한 번만 읽도록 읽고 있는 공지 */
    private final Map<String, Mono<Reading>> running = new ConcurrentHashMap<>();

    static boolean isReadable(String fileName) {
        return (AttachmentTextReader.isReadable(fileName) || AttachmentArchive.isArchive(fileName))
                && !PEOPLE_LIST.matcher(fileName).find();
    }

    /**
     * 이름이 나열됐을 수 있는 공지인지 제목으로 확인한다. 이미지는 AI에 보내야 내용을 알 수 있으므로 파일 이름보다 넓게 거른다.
     * "신입생(수시합격자) 입실신청 안내"나 "합격자 발표일정 변경 안내"는 명단이 아니다.
     */
    static boolean isPeopleListTitle(String title) {
        return PEOPLE_LIST.matcher(title).find() || PEOPLE_LIST_TITLE.matcher(title).find();
    }

    /**
     * @return 첨부파일의 글자. 읽지 못한 파일이 있으면 전에 저장한 것을 먼저 쓰고, 없으면 읽은 만큼만 돌려준다.
     * 아무것도 없으면 비어 있다.
     */
    Optional<AnnouncementAttachmentContent> read(Announcement announcement) {
        LocalDateTime now = LocalDateTime.now();
        Optional<AnnouncementAttachmentContent> saved = contentRepository.findById(announcement.getId())
                .filter(content -> content.getTitle().equals(announcement.getAnnouncementTitle()));
        if (saved.filter(content -> content.getFetchedAt().isAfter(now.minus(AnnouncementContentReader.EXPIRY)))
                .isPresent()) {
            return saved;
        }
        Optional<AnnouncementAttachmentContent> recent = saved.filter(
                content -> content.getFetchedAt().isAfter(now.minus(AnnouncementContentReader.MAX_AGE)));
        try {
            Reading reading = running.computeIfAbsent(announcement.getId(), id -> start(announcement)).block(TIME_LIMIT);
            if (reading.isComplete()) {
                return Optional.of(reading.content());
            }
            return recent.or(() -> Optional.of(reading.content()).filter(content -> !content.getContent().isEmpty()));
        } catch (RuntimeException exception) {
            log.warn("[AnnouncementAttachmentReader] 첨부파일 읽기 실패. announcementId: {}, error: {}",
                    announcement.getId(), exception.getMessage());
            return recent;
        }
    }

    /** 기다리던 답변이 먼저 포기해도 끝까지 읽어 저장하므로 다음 질문은 바로 답할 수 있다. */
    private Mono<Reading> start(Announcement announcement) {
        return Mono.fromCallable(() -> {
                    Reading reading = fetch(announcement);
                    if (reading.isComplete()) {
                        save(reading.content());
                    }
                    return reading;
                })
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(READ_LIMIT)
                .doFinally(signal -> running.remove(announcement.getId()))
                .cache();
    }

    private Reading fetch(Announcement announcement) throws InterruptedException {
        List<AnnouncementAttachment> attachments = bodyClient.fetchAttachments(announcement.getAnnouncementUrl());
        // 본문에는 첨부파일이 있었으므로, 점검 화면이거나 첨부파일을 내려받을 수 없는 도서관 공지다.
        if (attachments.isEmpty()) {
            throw new IllegalStateException("첨부파일 목록을 찾지 못함");
        }
        boolean isComplete = true;
        Set<String> read = new HashSet<>();
        StringBuilder content = new StringBuilder();
        for (List<AnnouncementAttachment> formats : selectTargets(attachments)) {
            for (AnnouncementAttachment attachment : formats) {
                int remaining = MAX_LENGTH - content.length();
                if (remaining <= 0 || read.contains(baseName(attachment))) {
                    break;
                }
                try {
                    readText(announcement, attachment).ifPresent(text -> {
                        read.add(baseName(attachment));
                        content.append("[첨부파일: ").append(attachment.name()).append("]\n")
                                .append(text.length() <= remaining ? text
                                        : text.substring(0, remaining) + "\n(파일이 길어 뒷부분은 생략됨)")
                                .append("\n\n");
                    });
                } catch (RuntimeException exception) {
                    isComplete = false;
                    log.warn("[AnnouncementAttachmentReader] 파일 읽기 실패. announcementId: {}, fileName: {}, error: {}",
                            announcement.getId(), attachment.name(), exception.getMessage());
                }
            }
        }
        return new Reading(AnnouncementAttachmentContent.builder()
                .announcementId(announcement.getId())
                .title(announcement.getAnnouncementTitle())
                .content(content.toString().strip())
                .unreadNames(attachments.stream()
                        .filter(attachment -> !read.contains(baseName(attachment)))
                        .map(AnnouncementAttachment::name)
                        .toList())
                .fetchedAt(LocalDateTime.now())
                .build(), isComplete);
    }

    /** 안내문을 먼저 읽고 빈 신청서는 뒤로 미룬다. 형식만 다른 같은 파일은 묶어, 앞의 것을 읽지 못할 때만 다음 것을 읽는다. */
    private static List<List<AnnouncementAttachment>> selectTargets(List<AnnouncementAttachment> attachments) {
        Map<String, List<AnnouncementAttachment>> targets = attachments.stream()
                .filter(attachment -> isReadable(attachment.name()))
                .sorted(Comparator.comparingInt(attachment -> order(attachment.name())))
                .collect(Collectors.groupingBy(
                        AnnouncementAttachmentReader::baseName, LinkedHashMap::new, Collectors.toList()));
        return targets.values().stream().limit(MAX_FILES).toList();
    }

    /** 엑셀과 압축 파일은 이름이 같은 문서가 있어도 내용이 달라 확장자를 남긴다. */
    private static String baseName(AnnouncementAttachment attachment) {
        if (DATA.matcher(attachment.name()).find()) {
            return attachment.name().replaceAll("\\s", "");
        }
        return attachment.name().replaceAll("\\.\\w+$", "").replaceAll("\\s", "");
    }

    /** 압축 파일 안의 파일은 폴더 이름을 빼고 본다. */
    private static int order(String path) {
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        boolean isData = DATA.matcher(fileName).find();
        if (GUIDE.matcher(fileName).find()) {
            return isData ? 2 : 0;
        }
        if (FORM.matcher(fileName).find()) {
            return isData ? 5 : 4;
        }
        return isData ? 3 : 1;
    }

    private Optional<String> readText(Announcement announcement, AnnouncementAttachment attachment)
            throws InterruptedException {
        return withPermit(downloading, () -> {
            Optional<byte[]> file = bodyClient.download(announcement.getAnnouncementUrl(), attachment);
            return file.isEmpty() ? Optional.empty()
                    : withPermit(parsing, () -> AttachmentArchive.isArchive(attachment.name())
                            ? readArchive(attachment.name(), file.get())
                            : textReader.read(attachment.name(), file.get()));
        });
    }

    /**
     * 압축 파일도 첨부파일 목록처럼 골라 읽는다. 폴더 이름만 '합격자 명단'이거나 캠퍼스마다 폴더를 나눈 파일이 있어 폴더까지 이름으로 쓴다.
     * 뒷부분이 잘려도 알 수 있도록 읽지 못한 파일을 맨 앞에 적는다.
     */
    private Optional<String> readArchive(String archiveName, byte[] archive) {
        try {
            List<AnnouncementAttachment> files = AttachmentArchive.list(archive).stream()
                    .map(path -> new AnnouncementAttachment(path, path))
                    .toList();
            Set<String> read = new HashSet<>();
            StringBuilder content = new StringBuilder();
            for (List<AnnouncementAttachment> formats : selectTargets(files)) {
                for (AnnouncementAttachment file : formats) {
                    if (read.contains(baseName(file))) {
                        break;
                    }
                    AttachmentArchive.read(archive, file.link())
                            .flatMap(bytes -> textReader.read(file.name(), bytes))
                            .ifPresent(text -> {
                                read.add(baseName(file));
                                content.append("[압축 파일 안의 파일: ").append(file.name()).append("]\n")
                                        .append(text).append('\n');
                            });
                }
            }
            if (content.isEmpty()) {
                return Optional.empty();
            }
            String unread = files.stream()
                    .filter(file -> !read.contains(baseName(file)))
                    .map(AnnouncementAttachment::name)
                    .limit(MAX_UNREAD_NAMES)
                    .collect(Collectors.joining(", "));
            return Optional.of((unread.isEmpty() ? "" : "(이 압축 파일에서 읽지 못한 파일: " + unread + ")\n")
                    + content.toString().strip());
        } catch (IOException | IllegalArgumentException exception) {
            log.info("[AnnouncementAttachmentReader] 압축 파일 읽기 실패. fileName: {}, error: {}",
                    archiveName, exception.toString());
            return Optional.empty();
        }
    }

    private static Optional<String> withPermit(Semaphore semaphore, PermittedTask task) throws InterruptedException {
        if (!semaphore.tryAcquire(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS)) {
            throw new IllegalStateException("다른 첨부파일을 읽는 중");
        }
        try {
            return task.run();
        } finally {
            semaphore.release();
        }
    }

    /** 저장하지 못해도 읽은 내용으로 답한다. */
    private void save(AnnouncementAttachmentContent content) {
        try {
            contentRepository.save(content);
        } catch (DataAccessException exception) {
            log.warn("[AnnouncementAttachmentReader] 첨부파일 저장 실패. announcementId: {}, error: {}",
                    content.getAnnouncementId(), exception.getMessage());
        }
    }

    @FunctionalInterface
    private interface PermittedTask {

        Optional<String> run() throws InterruptedException;
    }

    /** @param isComplete 연결 오류로 빠진 파일이 없는지. 빠진 파일이 있으면 저장하지 않고 다음에 다시 읽는다. */
    private record Reading(AnnouncementAttachmentContent content, boolean isComplete) {
    }
}
