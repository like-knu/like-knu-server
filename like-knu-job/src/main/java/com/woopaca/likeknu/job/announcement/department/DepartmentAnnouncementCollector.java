package com.woopaca.likeknu.job.announcement.department;

import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncement;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementClient;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementParser;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementWebUrlResolver;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.repository.DepartmentRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 학과 공지를 한 곳씩 간격을 두고 수집한다. 학과 홈페이지는 주소만 다르고 같은 시스템이라, 한꺼번에 요청하면 응답이 끊긴다.
 * 몇 분이 걸려서 다른 예약 작업이 밀리지 않도록 전용 스레드에서 실행한다.
 */
@Slf4j
@Service
public class DepartmentAnnouncementCollector {

    private static final String SEOUL = "Asia/Seoul";
    private static final int SHUTDOWN_TIMEOUT_SECONDS = 20;

    private final DepartmentRepository departmentRepository;
    private final DepartmentAnnouncementClient client;
    private final DepartmentAnnouncementParser parser;
    private final DepartmentAnnouncementWebUrlResolver webUrlResolver;
    private final DepartmentAnnouncementAppender appender;
    private final ApplicationEventPublisher eventPublisher;
    private final Duration interval;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "department-announcement"));
    private final AtomicBoolean running = new AtomicBoolean();
    private final CountDownLatch stopSignal = new CountDownLatch(1);

    public DepartmentAnnouncementCollector(DepartmentRepository departmentRepository,
                                           DepartmentAnnouncementClient client,
                                           DepartmentAnnouncementParser parser,
                                           DepartmentAnnouncementWebUrlResolver webUrlResolver,
                                           DepartmentAnnouncementAppender appender,
                                           ApplicationEventPublisher eventPublisher,
                                           @Value("${announcement.department-interval:2500ms}") Duration interval) {
        this.departmentRepository = departmentRepository;
        this.client = client;
        this.parser = parser;
        this.webUrlResolver = webUrlResolver;
        this.appender = appender;
        this.eventPublisher = eventPublisher;
        this.interval = interval;
    }

    /**
     * 수집을 시작시키고 바로 끝난다. 앞선 수집이 끝나지 않았으면 이번에는 건너뛴다.
     *
     * @return 수집을 시작했는지 여부
     */
    @Scheduled(cron = "30 5/30 8-19 * * MON-FRI", zone = SEOUL)
    public boolean start() {
        if (!running.compareAndSet(false, true)) {
            log.warn("[DepartmentAnnouncementCollector] 앞선 수집이 끝나지 않아 건너뜀");
            return false;
        }
        try {
            executor.execute(() -> {
                try {
                    collectAll();
                } catch (Exception e) {
                    log.error("[DepartmentAnnouncementCollector] 학과 공지 수집 실패", e);
                } finally {
                    running.set(false);
                }
            });
            return true;
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
    }

    void collectAll() throws InterruptedException {
        List<Department> departments =
                departmentRepository.findAllByCollectingTrueAndBoardUrlIsNotNullOrderByDisplayOrderAscIdAsc();
        int succeeded = 0;
        for (int i = 0; i < departments.size(); i++) {
            // 서버를 끌 때는 읽고 있던 학과까지만 마친다.
            boolean stopped = i == 0
                    ? stopSignal.getCount() == 0
                    : stopSignal.await(interval.toMillis(), TimeUnit.MILLISECONDS);
            if (stopped) {
                return;
            }
            if (collect(departments.get(i))) {
                succeeded++;
            }
        }
        log.info("[DepartmentAnnouncementCollector] 학과 공지 수집 완료. {}/{}", succeeded, departments.size());
    }

    private boolean collect(Department department) {
        try {
            String page = client.fetchBoardPage(department.getBoardUrl());
            List<DepartmentAnnouncement> announcements = parser.parse(page, department.getBoardUrl());
            if (announcements.isEmpty()) {
                log.warn("[DepartmentAnnouncementCollector] 읽은 글이 없음. department: {}", department.getName());
                return false;
            }
            Map<String, String> webUrls =
                    webUrlResolver.resolve(appender.findNewUrls(department.getId(), announcements));
            appender.append(department.getId(), announcements, webUrls, LocalDateTime.now(ZoneId.of(SEOUL)));
            return true;
        } catch (Exception e) {
            log.warn("[DepartmentAnnouncementCollector] 수집 실패. department: {}, message: {}",
                    department.getName(), e.getMessage());
            return false;
        }
    }

    /**
     * 가끔 응답이 없는 것은 다음 수집에서 해결되므로, 하루 종일 실패한 학과만 모아서 알린다.
     */
    @Scheduled(cron = "0 50 19 * * MON-FRI", zone = SEOUL)
    public void reportFailures() {
        LocalDateTime today = LocalDate.now(ZoneId.of(SEOUL)).atStartOfDay();
        List<String> failed = departmentRepository
                .findAllByCollectingTrueAndBoardUrlIsNotNullOrderByDisplayOrderAscIdAsc()
                .stream()
                .filter(department -> department.getLastCollectedAt() == null
                        || department.getLastCollectedAt().isBefore(today))
                .map(Department::getName)
                .toList();
        if (!failed.isEmpty()) {
            eventPublisher.publishEvent(new DepartmentCollectFailedEvent(failed));
        }
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        stopSignal.countDown();
        executor.shutdown();
        if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }
    }
}
