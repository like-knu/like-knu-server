package com.woopaca.likeknu.service.schedulealarm;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.ScheduleAlarm;
import com.woopaca.likeknu.entity.ScheduleAlarmSend;
import com.woopaca.likeknu.repository.ScheduleAlarmRepository;
import com.woopaca.likeknu.repository.ScheduleAlarmSendRepository;
import com.woopaca.likeknu.service.notification.PushNotification;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * 학생이 챙겨야 하는 학사일정을 각자 고른 시점에 알린다. 보낼 일정은 {@link ScheduleAlarmCalendarFinder}가 고른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchedulePushService {

    private static final String SEOUL = "Asia/Seoul";

    private final ScheduleAlarmCalendarFinder scheduleAlarmCalendarFinder;
    private final ScheduleAlarmRepository scheduleAlarmRepository;
    private final ScheduleAlarmSendRepository scheduleAlarmSendRepository;
    private final PushNotificationService pushNotificationService;

    @Scheduled(cron = "0 0 19 * * *", zone = SEOUL)
    public void sendThreeDaysBefore() {
        send(ScheduleAlarmTiming.THREE_DAYS_BEFORE, today());
    }

    @Scheduled(cron = "0 0 19 * * *", zone = SEOUL)
    public void sendDayBefore() {
        send(ScheduleAlarmTiming.DAY_BEFORE, today());
    }

    @Scheduled(cron = "0 0 8 * * *", zone = SEOUL)
    public void sendStartDay() {
        send(ScheduleAlarmTiming.START_DAY, today());
    }

    @Scheduled(cron = "0 0 9 * * *", zone = SEOUL)
    public void sendLastDay() {
        send(ScheduleAlarmTiming.LAST_DAY, today());
    }

    void send(ScheduleAlarmTiming timing, LocalDate today) {
        List<AcademicCalendar> calendars = scheduleAlarmCalendarFinder.find(timing, today);
        if (calendars.isEmpty()) {
            return;
        }
        List<Device> recipients = scheduleAlarmRepository.findAllByTiming(timing)
                .stream()
                .map(ScheduleAlarm::getDevice)
                .toList();
        if (recipients.isEmpty() || !claim(timing, today, recipients.size())) {
            return;
        }

        ScheduleAlarmMessage message = ScheduleAlarmMessage.of(timing, calendars);
        LocalDate openDate = timing == ScheduleAlarmTiming.LAST_DAY ? today : calendars.get(0).getStartDate();
        pushNotificationService.publish(PushNotification.ofTarget(
                NotificationType.SCHEDULE, message.title(), message.body(), null, openDate.toString()), recipients);
    }

    /**
     * 발송 이력을 먼저 저장해 발송 권한을 얻는다. 서버가 여러 대여도 유니크 제약으로 한 곳만 성공한다.
     */
    private boolean claim(ScheduleAlarmTiming timing, LocalDate today, int recipientCount) {
        try {
            scheduleAlarmSendRepository.saveAndFlush(new ScheduleAlarmSend(timing, today, recipientCount));
            return true;
        } catch (DataIntegrityViolationException e) {
            log.info("[SchedulePushService] 이미 발송한 학사일정 알림. timing: {}, date: {}", timing, today);
            return false;
        }
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of(SEOUL));
    }
}
