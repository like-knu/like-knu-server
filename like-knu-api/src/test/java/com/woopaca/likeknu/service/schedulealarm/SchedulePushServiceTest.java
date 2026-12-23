package com.woopaca.likeknu.service.schedulealarm;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.controller.dto.schedule.ScheduleDto;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Notification;
import com.woopaca.likeknu.entity.ScheduleAlarmRule;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.repository.ScheduleAlarmRepository;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static com.woopaca.likeknu.ScheduleAlarmTiming.DAY_BEFORE;
import static com.woopaca.likeknu.ScheduleAlarmTiming.LAST_DAY;
import static com.woopaca.likeknu.ScheduleAlarmTiming.START_DAY;
import static com.woopaca.likeknu.ScheduleAlarmTiming.THREE_DAYS_BEFORE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@RecordApplicationEvents
@DataJpaTest
@Import({ScheduleAlarmService.class, ScheduleAlarmCalendarFinder.class, SchedulePushService.class, PushNotificationService.class})
class SchedulePushServiceTest {

    private static final LocalDate START = LocalDate.of(2027, 2, 11);
    private static final LocalDate END = LocalDate.of(2027, 2, 17);

    @Autowired
    private ScheduleAlarmService scheduleAlarmService;
    @Autowired
    private SchedulePushService schedulePushService;
    @Autowired
    private ScheduleAlarmRepository scheduleAlarmRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ApplicationEvents events;

    @BeforeEach
    void setUp() {
        entityManager.persist(new ScheduleAlarmRule("수강신청", true, true));
        entityManager.persist(new ScheduleAlarmRule("수강포기", true, true));
        entityManager.persist(new ScheduleAlarmRule("등록", true, true));
        entityManager.persist(new ScheduleAlarmRule("고사", false, true));
        entityManager.persist(new ScheduleAlarmRule("시무식", true, false));
    }

    @DisplayName("고른 시점에만 알림을 보내고 알림 내역에 남긴다")
    @Test
    void sendsAtSelectedTiming() {
        saveCalendar("2027. 1학기 수강신청기간", START, END);
        subscribe("both", DAY_BEFORE, LAST_DAY);
        subscribe("three", THREE_DAYS_BEFORE);
        subscribe("start", START_DAY);

        schedulePushService.send(THREE_DAYS_BEFORE, START.minusDays(3));
        schedulePushService.send(DAY_BEFORE, START.minusDays(1));
        schedulePushService.send(START_DAY, START);
        schedulePushService.send(LAST_DAY, END);

        assertThat(messages()).extracting(ExpoPushMessage::to, ExpoPushMessage::title)
                .containsExactly(
                        tuple("token-three", "3일 뒤부터 1학기 수강신청 기간이에요"),
                        tuple("token-both", "내일부터 1학기 수강신청 기간이에요"),
                        tuple("token-start", "오늘부터 1학기 수강신청 기간이에요"),
                        tuple("token-both", "오늘은 1학기 수강신청 마지막 날이에요"));
        assertThat(messages().get(0).body()).startsWith("2월 11일(목) ~ 2월 17일(수)");
        assertThat(notificationRepository.findAll()).extracting(Notification::getTargetId)
                .containsExactlyInAnyOrder("2027-02-11", "2027-02-11", "2027-02-11", "2027-02-17");
    }

    @DisplayName("규칙에 없거나 꺼진 일정, 해당 날짜가 아닌 일정은 보내지 않는다")
    @Test
    void skipsUnrelatedCalendars() {
        saveCalendar("2학기 수업일수 1/4선", START, START);
        saveCalendar("시무식", START, START);
        saveCalendar("1학기 등록", START.plusDays(1), END);
        subscribe("device", DAY_BEFORE);

        schedulePushService.send(DAY_BEFORE, START.minusDays(1));

        assertThat(messages()).isEmpty();
    }

    @DisplayName("마지막 날 알림은 마감이 있는 여러 날짜의 일정에만 보낸다")
    @Test
    void lastDayOnlyForDeadlines() {
        saveCalendar("1학기 중간고사 기간", START, END);
        saveCalendar("1학기 등록", END, END);
        subscribe("device", LAST_DAY);

        schedulePushService.send(LAST_DAY, END);

        assertThat(messages()).isEmpty();
    }

    @DisplayName("표기만 다른 같은 일정은 한 번만 알린다")
    @Test
    void mergesDuplicatedCalendars() {
        saveCalendar("2027.1학기 신,편입생 수강신청", START, END);
        saveCalendar("2027. 1학기 신·편입생 수강신청기간", START, END);
        saveCalendar("2027. 1학기 신ㆍ편입생 수강신청", START, END);
        subscribe("device", DAY_BEFORE);

        schedulePushService.send(DAY_BEFORE, START.minusDays(1));

        assertThat(messages()).extracting(ExpoPushMessage::title)
                .containsExactly("내일부터 1학기 신·편입생 수강신청 기간이에요");
    }

    @DisplayName("기간과 규칙이 같아도 대상이 다른 일정은 따로 알린다")
    @Test
    void keepsDifferentCalendarsWithSamePeriod() {
        saveCalendar("1학기 재학생 등록", START, END);
        saveCalendar("1학기 신·편입생 등록", START, END);
        subscribe("device", DAY_BEFORE);

        schedulePushService.send(DAY_BEFORE, START.minusDays(1));

        assertThat(messages()).extracting(ExpoPushMessage::title)
                .containsExactly("내일 1학기 신·편입생 등록 외 1개 일정이 시작돼요");
        assertThat(messages().get(0).body()).contains("1학기 재학생 등록");
    }

    @DisplayName("같은 시점의 일정이 여러 개면 하나로 묶는다")
    @Test
    void groupsCalendars() {
        saveCalendar("2026. 1학기 재학생 등록", START, END);
        saveCalendar("2026. 1학기 신·편입생 수강신청", START, END.minusDays(1));
        subscribe("device", DAY_BEFORE, LAST_DAY);

        schedulePushService.send(DAY_BEFORE, START.minusDays(1));

        assertThat(messages()).hasSize(1);
        assertThat(messages().get(0).title()).isEqualTo("내일 1학기 신·편입생 수강신청 외 1개 일정이 시작돼요");
        assertThat(messages().get(0).body())
                .isEqualTo("1학기 신·편입생 수강신청 2월 11일(목) ~ 2월 16일(화)\n1학기 재학생 등록 2월 11일(목) ~ 2월 17일(수)");
    }

    @DisplayName("본문이 알림 내역에 저장할 수 있는 길이를 넘으면 들어가는 일정까지만 나열한다")
    @Test
    void limitsBodyLength() {
        LocalDate start = LocalDate.of(2026, 12, 21);
        LocalDate end = LocalDate.of(2026, 12, 31);
        for (String prefix : List.of("가", "나", "다")) {
            saveCalendar(prefix.repeat(26) + "수강신청", start, end);
        }
        subscribe("device", DAY_BEFORE);

        schedulePushService.send(DAY_BEFORE, start.minusDays(1));

        assertThat(messages()).hasSize(1);
        assertThat(messages().get(0).title()).contains("외 2개 일정");
        assertThat(messages().get(0).body()).hasSizeLessThanOrEqualTo(150);
        assertThat(messages().get(0).body().lines()).hasSize(2)
                .allSatisfy(line -> assertThat(line).endsWith("12월 21일(월) ~ 12월 31일(목)"));
    }

    @DisplayName("하루짜리 일정은 기간 대신 일정이 있다고 알린다")
    @Test
    void singleDayCalendar() {
        saveCalendar("1학기 추가등록", START, START);
        subscribe("device", DAY_BEFORE);

        schedulePushService.send(DAY_BEFORE, START.minusDays(1));

        assertThat(messages()).extracting(ExpoPushMessage::title).containsExactly("내일 1학기 추가등록 일정이 있어요");
        assertThat(messages().get(0).body()).startsWith("2월 11일(목)\n");
    }

    @DisplayName("알림 받을 시점을 바꾸고 모두 빼면 해제된다")
    @Test
    void updatesTimings() {
        subscribe("device", DAY_BEFORE, LAST_DAY);

        assertThat(scheduleAlarmService.updateScheduleAlarm("device", Set.of(LAST_DAY, START_DAY)).timings())
                .containsExactly(START_DAY, LAST_DAY);
        entityManager.flush();
        entityManager.clear();
        assertThat(scheduleAlarmService.getScheduleAlarm("device").timings()).containsExactly(START_DAY, LAST_DAY);

        scheduleAlarmService.updateScheduleAlarm("device", Set.of());
        assertThat(scheduleAlarmRepository.findAll()).isEmpty();
    }

    @DisplayName("앞으로 알릴 일정만 시작일이 이른 순으로 안내한다")
    @Test
    void upcomingSchedules() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        saveCalendar("2027. 1학기 등록기간", today.plusDays(10), today.plusDays(11));
        saveCalendar("1학기 수강신청 기간", today.minusDays(1), today.plusDays(20));
        saveCalendar("1학기 중간고사 기간", today.minusDays(3), today.minusDays(1));
        saveCalendar("1학기 개강", today.plusDays(1), today.plusDays(1));

        assertThat(scheduleAlarmService.getUpcomingSchedules()).extracting(ScheduleDto::contents)
                .containsExactly("1학기 수강신청", "1학기 등록");
    }

    @DisplayName("등록되지 않은 기기는 설정할 수 없다")
    @Test
    void unknownDevice() {
        assertThatThrownBy(() -> scheduleAlarmService.updateScheduleAlarm("unknown", Set.of(DAY_BEFORE)))
                .isInstanceOf(BusinessException.class);
    }

    private void saveCalendar(String contents, LocalDate start, LocalDate end) {
        entityManager.persistAndFlush(new AcademicCalendar(contents, start, end));
    }

    private void subscribe(String deviceId, ScheduleAlarmTiming... timings) {
        entityManager.persistAndFlush(Device.builder()
                .id(deviceId)
                .campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken("token-" + deviceId)
                .build());
        scheduleAlarmService.updateScheduleAlarm(deviceId, Set.of(timings));
        entityManager.flush();
    }

    private List<ExpoPushMessage> messages() {
        return events.stream(PushDispatchEvent.class)
                .flatMap(event -> event.messages().stream())
                .toList();
    }
}
