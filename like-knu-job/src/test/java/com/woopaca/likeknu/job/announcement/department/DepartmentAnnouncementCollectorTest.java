package com.woopaca.likeknu.job.announcement.department;

import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncement;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementClient;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementParser;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncementWebUrlResolver;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.repository.DepartmentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DepartmentAnnouncementCollectorTest {

    private static final List<DepartmentAnnouncement> ANNOUNCEMENTS =
            List.of(new DepartmentAnnouncement("공지", "https://a/1", LocalDate.now()));

    private final DepartmentRepository departmentRepository = mock(DepartmentRepository.class);
    private final DepartmentAnnouncementClient client = mock(DepartmentAnnouncementClient.class);
    private final DepartmentAnnouncementParser parser = mock(DepartmentAnnouncementParser.class);
    private final DepartmentAnnouncementWebUrlResolver webUrlResolver = mock(DepartmentAnnouncementWebUrlResolver.class);
    private final DepartmentAnnouncementAppender appender = mock(DepartmentAnnouncementAppender.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final DepartmentAnnouncementCollector collector = new DepartmentAnnouncementCollector(
            departmentRepository, client, parser, webUrlResolver, appender, eventPublisher, Duration.ofMillis(1));

    @AfterEach
    void tearDown() throws InterruptedException {
        collector.shutdown();
    }

    @Test
    @DisplayName("한 학과가 실패하거나 읽은 글이 없어도 다음 학과를 수집한다")
    void continuesAfterFailure() throws InterruptedException {
        givenDepartments(department(1L, null), department(2L, null), department(3L, null));
        when(client.fetchBoardPage("https://board/1")).thenThrow(new IllegalStateException("timeout"));
        when(client.fetchBoardPage("https://board/2")).thenReturn("empty");
        when(client.fetchBoardPage("https://board/3")).thenReturn("page");
        when(parser.parse("empty", "https://board/2")).thenReturn(List.of());
        when(parser.parse("page", "https://board/3")).thenReturn(ANNOUNCEMENTS);

        collector.collectAll();

        verify(appender, never()).append(eq(1L), any(), any(), any());
        verify(appender, never()).append(eq(2L), any(), any(), any());
        verify(appender).append(eq(3L), eq(ANNOUNCEMENTS), any(), any());
    }

    @Test
    @DisplayName("앞선 수집이 끝나지 않았으면 건너뛰고, 끝나면 다시 시작한다")
    void skipsWhileRunning() throws InterruptedException {
        givenDepartments(department(1L, null));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(client.fetchBoardPage(anyString())).thenAnswer(invocation -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return "page";
        });
        when(parser.parse(any(), any())).thenReturn(ANNOUNCEMENTS);

        assertThat(collector.start()).isTrue();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(collector.start()).isFalse();
        release.countDown();

        verify(appender, timeout(5000)).append(eq(1L), any(), any(), any());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean restarted = false;
        while (!restarted && System.nanoTime() < deadline) {
            restarted = collector.start();
            Thread.sleep(5);
        }
        assertThat(restarted).isTrue();
    }

    @Test
    @DisplayName("서버를 끄면 읽고 있던 학과까지만 저장하고 멈춘다")
    void stopsAfterCurrentDepartment() throws InterruptedException {
        givenDepartments(department(1L, null), department(2L, null));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(client.fetchBoardPage(anyString())).thenAnswer(invocation -> {
            entered.countDown();
            release.await(5, TimeUnit.SECONDS);
            return "page";
        });
        when(parser.parse(any(), any())).thenReturn(ANNOUNCEMENTS);

        collector.start();
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        Thread shutdown = new Thread(() -> {
            try {
                collector.shutdown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        shutdown.start();
        Thread.sleep(50);
        release.countDown();
        shutdown.join(5000);

        verify(appender).append(eq(1L), any(), any(), any());
        verify(client, never()).fetchBoardPage("https://board/2");
    }

    @Test
    @DisplayName("오늘 한 번도 수집하지 못한 학과만 모아서 알린다")
    void reportsDepartmentsFailedAllDay() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        givenDepartments(department(1L, now), department(2L, now.minusDays(1)), department(3L, null));

        collector.reportFailures();

        verify(eventPublisher).publishEvent(new DepartmentCollectFailedEvent(List.of("학과2", "학과3")));
    }

    private void givenDepartments(Department... departments) {
        when(departmentRepository.findAllByCollectingTrueAndBoardUrlIsNotNullOrderByDisplayOrderAscIdAsc())
                .thenReturn(List.of(departments));
    }

    private static Department department(Long id, LocalDateTime lastCollectedAt) {
        Department department = Department.builder()
                .name("학과" + id)
                .college("대학")
                .homepageUrl("https://home/" + id)
                .boardUrl("https://board/" + id)
                .collecting(true)
                .lastCollectedAt(lastCollectedAt)
                .build();
        ReflectionTestUtils.setField(department, "id", id);
        return department;
    }
}
