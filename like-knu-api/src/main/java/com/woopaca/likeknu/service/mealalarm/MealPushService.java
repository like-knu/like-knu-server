package com.woopaca.likeknu.service.mealalarm;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.MealAlarm;
import com.woopaca.likeknu.entity.MealAlarmSend;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.repository.MealAlarmRepository;
import com.woopaca.likeknu.repository.MealAlarmSendRepository;
import com.woopaca.likeknu.repository.MenuRepository;
import com.woopaca.likeknu.service.notification.event.PushDispatchEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 구독한 식당의 오늘 메뉴를 배식 시작 30분 전쯤 푸시로 보낸다.
 * 매일 발송되어 공지 알림을 가리지 않도록 알림 내역(notification)에는 저장하지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MealPushService {

    private static final String SEOUL = "Asia/Seoul";

    private final MealAlarmRepository mealAlarmRepository;
    private final MealAlarmSendRepository mealAlarmSendRepository;
    private final MenuRepository menuRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Scheduled(cron = "0 0 11 * * *", zone = SEOUL)
    public void sendLunch() {
        send(MealType.LUNCH, LocalDate.now(ZoneId.of(SEOUL)));
    }

    @Scheduled(cron = "0 0 17 * * *", zone = SEOUL)
    public void sendDinner() {
        send(MealType.DINNER, LocalDate.now(ZoneId.of(SEOUL)));
    }

    void send(MealType mealType, LocalDate date) {
        Map<String, List<MealAlarm>> alarmsByCafeteria = mealAlarmRepository.findAllByMealType(mealType)
                .stream()
                .collect(Collectors.groupingBy(alarm -> alarm.getCafeteria().getId()));

        alarmsByCafeteria.values().forEach(alarms -> {
            Cafeteria cafeteria = alarms.get(0).getCafeteria();
            try {
                sendCafeteriaMenu(cafeteria, mealType, date, alarms);
            } catch (RuntimeException e) {
                log.error("[MealPushService] 식당메뉴 알림 발송 실패. cafeteriaId: {}, mealType: {}",
                        cafeteria.getId(), mealType, e);
            }
        });
    }

    private void sendCafeteriaMenu(Cafeteria cafeteria, MealType mealType, LocalDate date, List<MealAlarm> alarms) {
        Optional<String> summary = menuRepository.findByCafeteriaAndMenuDate(cafeteria, date)
                .stream()
                .filter(menu -> menu.getMealType() == mealType)
                .map(Menu::getMenus)
                .flatMap(menus -> MealMenuSummarizer.summarize(menus).stream())
                .findFirst();
        if (summary.isEmpty()) {
            return;
        }

        List<String> tokens = alarms.stream()
                .map(MealAlarm::getDevice)
                .map(Device::getExpoPushToken)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        if (tokens.isEmpty() || !claim(cafeteria, mealType, date, tokens.size())) {
            return;
        }

        String title = String.format("오늘 %s %s 🍚", cafeteria.getCafeteriaName(), mealType.getKorean());
        Map<String, String> data = Map.of(
                "type", NotificationType.MEAL_MENU.name(),
                "cafeteriaId", cafeteria.getId(),
                "mealType", mealType.name()
        );
        List<ExpoPushMessage> messages = tokens.stream()
                .map(token -> ExpoPushMessage.of(token, title, summary.get(), data))
                .toList();
        eventPublisher.publishEvent(new PushDispatchEvent(NotificationType.MEAL_MENU, messages.size(), messages));
    }

    /**
     * 발송 이력을 먼저 저장해 발송 권한을 얻는다. 서버가 여러 대여도 유니크 제약으로 한 곳만 성공한다.
     */
    private boolean claim(Cafeteria cafeteria, MealType mealType, LocalDate date, int recipientCount) {
        try {
            mealAlarmSendRepository.saveAndFlush(new MealAlarmSend(cafeteria.getId(), mealType, date, recipientCount));
            return true;
        } catch (DataIntegrityViolationException e) {
            log.info("[MealPushService] 이미 발송한 식당메뉴 알림. cafeteriaId: {}, mealType: {}, date: {}",
                    cafeteria.getId(), mealType, date);
            return false;
        }
    }
}
