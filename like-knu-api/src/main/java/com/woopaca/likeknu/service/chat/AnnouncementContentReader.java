package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.collector.announcement.content.AnnouncementBody;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementDeletedException;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementContent;
import com.woopaca.likeknu.repository.AnnouncementContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 공지 본문을 원문에서 읽고 저장해 둔다. 원문을 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 없이 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AnnouncementContentReader {

    /** 기간 연장처럼 원문이 고쳐질 수 있어 하루가 지나면 다시 읽는다. */
    static final Duration EXPIRY = Duration.ofHours(24);
    /** 원문을 읽지 못할 때 전에 저장한 본문을 대신 쓰는 기간 */
    static final Duration MAX_AGE = Duration.ofDays(7);
    /** TEXT 컬럼과 AI 비용을 넘지 않는 길이. 공지 대부분은 이보다 훨씬 짧다. */
    static final int MAX_LENGTH = 6_000;
    private static final int MAX_ATTACHMENTS = 20;

    private final AnnouncementBodyClient bodyClient;
    private final AnnouncementContentRepository contentRepository;

    /**
     * @return 본문. 원문에 연결하지 못하면 전에 저장한 본문을 돌려주므로 {@link #isOutdated}로 확인한다.
     * 너무 오래됐거나 저장한 본문이 없으면 비어 있다. 학교가 지운 공지는 {@link AnnouncementContent#isDeleted}가 true다.
     */
    Optional<AnnouncementContent> read(Announcement announcement) {
        return read(announcement, () -> bodyClient.fetch(announcement.getAnnouncementUrl()));
    }

    /** @param timeLimit 원문을 기다릴 시간. 지나면 연결하지 못한 것으로 본다. */
    Optional<AnnouncementContent> read(Announcement announcement, Duration timeLimit) {
        return read(announcement, () -> Mono.fromCallable(() -> bodyClient.fetch(announcement.getAnnouncementUrl()))
                .subscribeOn(Schedulers.boundedElastic())
                .block(timeLimit));
    }

    private Optional<AnnouncementContent> read(Announcement announcement, Supplier<Optional<AnnouncementBody>> source) {
        Optional<AnnouncementContent> saved = contentRepository.findById(announcement.getId());
        LocalDateTime now = LocalDateTime.now();
        if (saved.filter(content -> !isOutdated(content, announcement)).isPresent()) {
            return saved;
        }
        try {
            Optional<AnnouncementContent> fetched = source.get()
                    .map(body -> toContent(announcement, body, now));
            fetched.ifPresentOrElse(this::save, () -> log.warn(
                    "[AnnouncementContentReader] 본문을 찾지 못함. announcementId: {}", announcement.getId()));
            return fetched;
        } catch (AnnouncementDeletedException exception) {
            AnnouncementContent deleted = AnnouncementContent.builder()
                    .announcementId(announcement.getId())
                    .title(announcement.getAnnouncementTitle())
                    .content("")
                    .attachments(List.of())
                    .deleted(true)
                    .fetchedAt(now)
                    .build();
            save(deleted);
            return Optional.of(deleted);
        } catch (RuntimeException exception) {
            log.warn("[AnnouncementContentReader] 원문 읽기 실패. announcementId: {}, error: {}",
                    announcement.getId(), exception.getMessage());
            return saved.filter(content -> content.getFetchedAt().isAfter(now.minus(MAX_AGE)));
        }
    }

    /** 하루가 지났거나, 읽은 뒤에 제목이 바뀌어 본문도 고쳐졌을 수 있는지 확인한다. */
    static boolean isOutdated(AnnouncementContent content, Announcement announcement) {
        return content.getFetchedAt().isBefore(LocalDateTime.now().minus(EXPIRY))
                || !announcement.getAnnouncementTitle().equals(content.getTitle());
    }

    private AnnouncementContent toContent(Announcement announcement, AnnouncementBody body, LocalDateTime now) {
        String text = body.text().length() <= MAX_LENGTH
                ? body.text()
                : body.text().substring(0, MAX_LENGTH) + "\n(본문이 길어 뒷부분은 생략됨)";
        return AnnouncementContent.builder()
                .announcementId(announcement.getId())
                .title(announcement.getAnnouncementTitle())
                .content(text)
                .hasImage(body.hasImage())
                .attachments(body.attachments().stream().limit(MAX_ATTACHMENTS).toList())
                .fetchedAt(now)
                .build();
    }

    /** 같은 공지를 동시에 읽으면 저장이 겹칠 수 있다. 저장하지 못해도 읽은 내용으로 답한다. */
    private void save(AnnouncementContent content) {
        try {
            contentRepository.save(content);
        } catch (DataAccessException exception) {
            log.warn("[AnnouncementContentReader] 본문 저장 실패. announcementId: {}, error: {}",
                    content.getAnnouncementId(), exception.getMessage());
        }
    }
}
