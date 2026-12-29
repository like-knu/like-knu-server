package com.woopaca.likeknu.service.chat;

import com.anthropic.errors.BadRequestException;
import com.woopaca.likeknu.collector.announcement.content.AnnouncementBodyClient;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.AnnouncementImageContent;
import com.woopaca.likeknu.repository.AnnouncementImageContentRepository;
import com.woopaca.likeknu.service.chat.AnnouncementImage.Pieces;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 공지 이미지의 글자를 읽고 저장해 둔다. 이미지를 기다리는 동안 DB 연결을 잡지 않도록 트랜잭션 없이 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AnnouncementImageReader {

    static final int MAX_LENGTH = 15_000;
    /** 아이콘은 세지 않는다. */
    static final int MAX_IMAGES = 8;
    private static final int MAX_DOWNLOADS = 30;
    /** 서버 메모리가 작아 이미지는 둘까지만 들고 있고, 한 번에 하나씩만 펼친다. */
    private static final int MAX_CONCURRENT = 2;
    /** 답변이 공지 하나의 이미지를 기다리는 시간 */
    private static final Duration TIME_LIMIT = Duration.ofSeconds(25);
    /** 남은 시간이 이보다 짧으면 새로 읽지 않는다. */
    private static final Duration MIN_TIME_LIMIT = Duration.ofSeconds(1);
    /** 답변이 더 기다리지 않아도 이어서 읽고 저장하는 시간 */
    private static final Duration READ_LIMIT = Duration.ofSeconds(90);
    private static final Duration WAIT_LIMIT = Duration.ofSeconds(30);
    /** 읽지 못한 이미지를 다시 받기까지 기다리는 시간 */
    private static final Duration RETRY_DELAY = Duration.ofMinutes(5);
    private static final int MAX_REMEMBERED = 200;
    private static final int MAX_KEY_LENGTH = 1_000;

    private final AnnouncementBodyClient bodyClient;
    private final ImageTextReader textReader;
    private final AnnouncementImageContentRepository contentRepository;
    private final Semaphore reading = new Semaphore(MAX_CONCURRENT, true);
    private final Semaphore splitting = new Semaphore(1, true);
    /** 새 공지를 여럿이 함께 물어도 한 번만 읽도록 읽고 있는 공지 */
    private final Map<String, Mono<Reading>> running = new ConcurrentHashMap<>();
    /** 이미지 하나를 읽지 못해 공지를 저장하지 못해도 나머지를 AI로 다시 읽지 않도록 이미지마다 기억한다. */
    private final Map<String, Result> remembered = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Result> eldest) {
            return size() > MAX_REMEMBERED;
        }
    });

    /**
     * @param meter     이미지를 읽는 비용을 적을 곳. 여럿이 함께 물으면 먼저 물은 질문에만 적는다.
     * @param timeLimit 답변이 이미지를 더 기다릴 수 있는 시간
     * @return 이미지의 글자. 읽지 못한 이미지가 있으면 전에 저장한 것을 먼저 쓰고, 없으면 읽은 만큼만 돌려준다.
     * 아무것도 없으면 비어 있다.
     */
    Optional<AnnouncementImageContent> read(Announcement announcement, ChatUsageMeter meter, Duration timeLimit) {
        LocalDateTime now = LocalDateTime.now();
        Optional<AnnouncementImageContent> saved = contentRepository.findById(announcement.getId())
                .filter(content -> content.getTitle().equals(announcement.getAnnouncementTitle()));
        if (saved.filter(content -> content.getFetchedAt().isAfter(now.minus(AnnouncementContentReader.EXPIRY)))
                .isPresent()) {
            return saved;
        }
        Optional<AnnouncementImageContent> recent = saved.filter(
                content -> content.getFetchedAt().isAfter(now.minus(AnnouncementContentReader.MAX_AGE)));
        if (timeLimit.compareTo(MIN_TIME_LIMIT) < 0) {
            return recent;
        }
        try {
            Reading result = await(announcement, meter, timeLimit.compareTo(TIME_LIMIT) < 0 ? timeLimit : TIME_LIMIT);
            if (result.isComplete()) {
                return Optional.of(result.content());
            }
            return recent.or(() -> Optional.of(result.content()).filter(content -> !content.getContent().isEmpty()));
        } catch (RuntimeException exception) {
            log.warn("[AnnouncementImageReader] 이미지 읽기 실패. announcementId: {}, error: {}",
                    announcement.getId(), exception.getMessage());
            return recent;
        }
    }

    private Reading await(Announcement announcement, ChatUsageMeter meter, Duration timeLimit) {
        try {
            return running.computeIfAbsent(announcement.getId(), id -> start(announcement, meter)).block(timeLimit);
        } catch (AnswerClosedException exception) {
            if (meter.isClosed()) {
                throw exception;
            }
            // 먼저 물은 사람이 답변을 멈췄으므로 이 질문이 이어서 읽는다.
            return running.computeIfAbsent(announcement.getId(), id -> start(announcement, meter)).block(timeLimit);
        }
    }

    /** 기다리던 답변이 먼저 포기해도 끝까지 읽어 저장하므로 다음 질문은 바로 답할 수 있다. */
    private Mono<Reading> start(Announcement announcement, ChatUsageMeter meter) {
        return Mono.fromCallable(() -> bodyClient.fetchImages(announcement.getAnnouncementUrl()))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(links -> readAll(announcement, links, meter))
                .publishOn(Schedulers.boundedElastic())
                .doOnNext(result -> {
                    if (result.isComplete()) {
                        save(result.content());
                    }
                })
                .timeout(READ_LIMIT)
                // 결과를 알리기 전에 지워야 기다리던 질문이 끝난 읽기를 다시 잡지 않는다.
                .doOnTerminate(() -> running.remove(announcement.getId()))
                .cache();
    }

    private Mono<Reading> readAll(Announcement announcement, List<String> links, ChatUsageMeter meter) {
        // 본문에는 이미지가 있었으므로 점검 화면이다.
        if (links.isEmpty()) {
            return Mono.error(new IllegalStateException("이미지를 찾지 못함"));
        }
        if (!meter.reserveImages(links.stream().limit(MAX_IMAGES).map(link -> keyOf(announcement, link)).toList())) {
            return Mono.error(new AnswerClosedException());
        }
        List<String> targets = links.stream().limit(MAX_DOWNLOADS).toList();
        AtomicInteger count = new AtomicInteger();
        return Flux.fromIterable(targets)
                .flatMapSequential(link -> Mono.fromCallable(() -> readImage(announcement, link, meter, count))
                        .subscribeOn(Schedulers.boundedElastic()), MAX_CONCURRENT)
                .collectList()
                .map(results -> toReading(announcement, results, links.size() - targets.size()));
    }

    /** @param count 지금까지 읽은 이미지 수 */
    private Result readImage(Announcement announcement, String link, ChatUsageMeter meter, AtomicInteger count) {
        String key = keyOf(announcement, link);
        boolean isSent = false;
        try {
            Result previous = remembered.get(key);
            if (previous != null && previous.isFresh()) {
                return previous.status() == Status.READ && count.incrementAndGet() > MAX_IMAGES
                        ? Result.of(Status.UNREADABLE) : previous;
            }
            if (count.get() >= MAX_IMAGES) {
                return Result.of(Status.UNREADABLE);
            }
            if (!reading.tryAcquire(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("[AnnouncementImageReader] 다른 이미지를 읽는 중. announcementId: {}", announcement.getId());
                return Result.of(Status.FAILED);
            }
            try {
                Optional<Pieces> pieces = split(announcement, link);
                if (pieces.isEmpty()) {
                    return remember(key, Result.of(Status.UNREADABLE));
                }
                if (pieces.get().images().isEmpty()) {
                    return remember(key, Result.of(Status.DECORATION));
                }
                if (count.incrementAndGet() > MAX_IMAGES) {
                    return Result.of(Status.UNREADABLE);
                }
                isSent = true;
                String notice = pieces.get().isTruncated() ? "\n(이미지가 길어 뒷부분은 읽지 못함)" : "";
                return remember(key, textReader.read(pieces.get().images(), meter, key)
                        .map(text -> new Result(text + notice, Status.READ, LocalDateTime.now()))
                        .orElseGet(() -> Result.of(Status.UNREADABLE)));
            } finally {
                reading.release();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Result.of(Status.FAILED);
        } catch (RuntimeException exception) {
            log.warn("[AnnouncementImageReader] 이미지 1개 읽기 실패. announcementId: {}, link: {}, error: {}",
                    announcement.getId(), link, exception.getMessage());
            // 크레딧을 채우면 바로 읽을 수 있으므로 실패를 기억하지 않는다.
            if (ChatBudget.isAccountError(exception)) {
                return Result.of(Status.FAILED);
            }
            // AI가 받지 않는 이미지는 다시 보내도 같다.
            return remember(key, Result.of(
                    exception instanceof BadRequestException ? Status.UNREADABLE : Status.FAILED));
        } finally {
            if (!isSent) {
                meter.rejectImage(key);
            }
        }
    }

    private Result remember(String key, Result result) {
        // 이미지가 통째로 들어 있는 주소는 어차피 읽지 못하고 메모리만 차지한다.
        if (key.length() > MAX_KEY_LENGTH) {
            return result;
        }
        remembered.remove(key);
        remembered.put(key, result);
        return result;
    }

    private Optional<Pieces> split(Announcement announcement, String link) throws InterruptedException {
        Optional<byte[]> file = bodyClient.downloadImage(announcement.getAnnouncementUrl(), link);
        if (file.isEmpty()) {
            return Optional.empty();
        }
        splitting.acquire();
        try {
            return AnnouncementImage.split(file.get());
        } finally {
            splitting.release();
        }
    }

    private static Reading toReading(Announcement announcement, List<Result> results, int skipped) {
        List<String> texts = results.stream()
                .map(Result::text)
                .filter(text -> !text.isEmpty())
                .toList();
        String content = texts.size() == 1 ? texts.get(0) : IntStream.range(0, texts.size())
                .mapToObj(i -> "[이미지 " + (i + 1) + "]\n" + texts.get(i))
                .collect(Collectors.joining("\n\n"));
        int unread = (int) results.stream()
                .filter(result -> result.status() == Status.UNREADABLE || result.status() == Status.FAILED)
                .count();
        return new Reading(AnnouncementImageContent.builder()
                .announcementId(announcement.getId())
                .title(announcement.getAnnouncementTitle())
                .content(content.length() <= MAX_LENGTH ? content
                        : content.substring(0, MAX_LENGTH) + "\n(이미지의 글이 길어 뒷부분은 생략됨)")
                .unreadCount(unread + skipped)
                // 기억해 둔 이미지를 썼으면 그 이미지를 읽은 때부터 하루가 지나면 다시 읽는다.
                .fetchedAt(results.stream().map(Result::readAt).min(LocalDateTime::compareTo).orElseThrow())
                .build(), results.stream().noneMatch(result -> result.status() == Status.FAILED));
    }

    /** 공지가 고쳐지면 이미지도 다시 읽도록 제목을 함께 넣는다. */
    private static String keyOf(Announcement announcement, String link) {
        return announcement.getId() + " " + announcement.getAnnouncementTitle() + " " + link;
    }

    /** 저장하지 못해도 읽은 내용으로 답한다. */
    private void save(AnnouncementImageContent content) {
        try {
            contentRepository.save(content);
        } catch (DataAccessException exception) {
            log.warn("[AnnouncementImageReader] 이미지 글자 저장 실패. announcementId: {}, error: {}",
                    content.getAnnouncementId(), exception.getMessage());
        }
    }

    /**
     * DECORATION은 읽을 필요가 없는 아이콘이나 구분선, UNREADABLE은 다시 읽어도 읽지 못하는 이미지,
     * FAILED는 연결 오류처럼 나중에는 읽을 수 있는 이미지다.
     */
    private enum Status {
        READ, DECORATION, UNREADABLE, FAILED
    }

    private record Result(String text, Status status, LocalDateTime readAt) {

        private static Result of(Status status) {
            return new Result("", status, LocalDateTime.now());
        }

        private boolean isFresh() {
            return readAt.isAfter(LocalDateTime.now()
                    .minus(status == Status.FAILED ? RETRY_DELAY : AnnouncementContentReader.EXPIRY));
        }
    }

    /** @param isComplete 연결 오류로 빠진 이미지가 없는지. 빠진 이미지가 있으면 저장하지 않고 다음에 다시 읽는다. */
    private record Reading(AnnouncementImageContent content, boolean isComplete) {
    }

    /** 이미지를 읽기 전에 답변이 끝나 비용을 적을 곳이 없다. */
    private static class AnswerClosedException extends RuntimeException {

        private AnswerClosedException() {
            super("답변이 먼저 끝남");
        }
    }
}
