package com.woopaca.likeknu.service.mealalarm;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.controller.dto.mealalarm.MealAlarmResponse;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.expo.ExpoPushMessage;
import com.woopaca.likeknu.external.expo.ExpoPushTokensInvalidatedEvent;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.MealAlarmRepository;
import com.woopaca.likeknu.repository.MealAlarmSendRepository;
import com.woopaca.likeknu.repository.NotificationRepository;
import com.woopaca.likeknu.service.notification.InvalidPushTokenCleaner;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static com.woopaca.likeknu.MealType.BREAKFAST;
import static com.woopaca.likeknu.MealType.DINNER;
import static com.woopaca.likeknu.MealType.LUNCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RecordApplicationEvents
@DataJpaTest
@Import({MealAlarmService.class, MealPushService.class, PushNotificationService.class,
        InvalidPushTokenCleaner.class})
class MealAlarmServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final String MENUS = "쌀밥 된장찌개 제육볶음 계란말이 포기김치";

    @Autowired
    private MealAlarmService mealAlarmService;
    @Autowired
    private MealPushService mealPushService;
    @Autowired
    private InvalidPushTokenCleaner invalidPushTokenCleaner;
    @Autowired
    private MealAlarmRepository mealAlarmRepository;
    @Autowired
    private MealAlarmSendRepository mealAlarmSendRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ApplicationEvents events;

    private Cafeteria dormitory;
    private Cafeteria lunchOnly;

    @BeforeEach
    void setUp() {
        dormitory = saveCafeteria("dorm", "비전/블룸", "17:30 ~ 19:00");
        lunchOnly = saveCafeteria("student", "학생식당", null);
        saveDevice("device-1", "token-1");
        saveDevice("device-2", "token-2");
        saveDevice("no-token", null);
    }

    @Test
    @DisplayName("구독한 끼니와 식당을 바꾸고, 끼니를 모두 끄면 구독이 해제된다")
    void updatesSubscription() {
        assertThat(mealAlarmService.getMealAlarm("device-1").mealTypes()).isEmpty();

        mealAlarmService.updateMealAlarm("device-1", "dorm", Set.of(LUNCH, DINNER));
        assertThat(mealAlarmService.getMealAlarm("device-1"))
                .isEqualTo(new MealAlarmResponse("dorm", "비전/블룸", List.of(LUNCH, DINNER)));

        mealAlarmService.updateMealAlarm("device-1", "student", Set.of(LUNCH));
        assertThat(mealAlarmService.getMealAlarm("device-1"))
                .isEqualTo(new MealAlarmResponse("student", "학생식당", List.of(LUNCH)));

        mealAlarmService.updateMealAlarm("device-1", null, Set.of());
        assertThat(mealAlarmService.getMealAlarm("device-1").cafeteriaId()).isNull();
        assertThat(mealAlarmRepository.count()).isZero();
    }

    @Test
    @DisplayName("등록되지 않은 기기, 없는 식당, 운영하지 않는 끼니와 아침은 구독할 수 없다")
    void rejectsInvalidSubscription() {
        assertThatThrownBy(() -> mealAlarmService.updateMealAlarm("unknown", "dorm", Set.of(LUNCH)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> mealAlarmService.updateMealAlarm("device-1", "unknown", Set.of(LUNCH)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> mealAlarmService.updateMealAlarm("device-1", "student", Set.of(DINNER)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> mealAlarmService.updateMealAlarm("device-1", "dorm", Set.of(BREAKFAST)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("해당 끼니를 구독한 기기에만 오늘 메뉴를 보내고 알림 내역에는 저장하지 않는다")
    void sendsMenuToSubscribers() {
        saveMenu(dormitory, LUNCH, TODAY, MENUS);
        saveMenu(dormitory, DINNER, TODAY, "카레라이스 어묵국 돈까스");
        mealAlarmService.updateMealAlarm("device-1", "dorm", Set.of(LUNCH, DINNER));
        mealAlarmService.updateMealAlarm("device-2", "dorm", Set.of(DINNER));
        mealAlarmService.updateMealAlarm("no-token", "dorm", Set.of(LUNCH));

        mealPushService.send(LUNCH, TODAY);

        List<ExpoPushMessage> messages = sentMessages();
        assertThat(messages).extracting(ExpoPushMessage::to).containsExactly("token-1");
        assertThat(messages.get(0).title()).isEqualTo("오늘 비전/블룸 점심 🍚");
        assertThat(messages.get(0).body()).isEqualTo("된장찌개, 제육볶음, 계란말이 외 2개");
        assertThat(messages.get(0).data())
                .containsEntry("type", "MEAL_MENU")
                .containsEntry("cafeteriaId", "dorm")
                .containsEntry("mealType", "LUNCH");
        assertThat(notificationRepository.count()).isZero();
        assertThat(mealAlarmSendRepository.findAll()).singleElement()
                .satisfies(send -> assertThat(send.getRecipientCount()).isEqualTo(1));
    }

    @Test
    @DisplayName("오늘 메뉴가 없거나 운영하지 않으면 보내지 않는다")
    void skipsWhenNoMenu() {
        saveMenu(dormitory, LUNCH, TODAY, "운영없음");
        saveMenu(lunchOnly, LUNCH, TODAY.plusDays(1), MENUS);
        mealAlarmService.updateMealAlarm("device-1", "dorm", Set.of(LUNCH));
        mealAlarmService.updateMealAlarm("device-2", "student", Set.of(LUNCH));

        mealPushService.send(LUNCH, TODAY);

        assertThat(sentMessages()).isEmpty();
        assertThat(mealAlarmSendRepository.count()).isZero();
    }

    @Test
    @DisplayName("같은 식당과 끼니의 알림은 하루에 한 번만 보낸다")
    void sendsOncePerDay() {
        saveMenu(dormitory, LUNCH, TODAY, MENUS);
        mealAlarmService.updateMealAlarm("device-1", "dorm", Set.of(LUNCH));

        mealPushService.send(LUNCH, TODAY);
        mealPushService.send(LUNCH, TODAY);

        assertThat(sentMessages()).hasSize(1);
    }

    @Test
    @DisplayName("더 이상 받을 수 없는 토큰만 지운다")
    void clearsInvalidatedTokens() {
        invalidPushTokenCleaner.onTokensInvalidated(new ExpoPushTokensInvalidatedEvent(List.of("token-1")));

        assertThat(deviceRepository.findById("device-1").orElseThrow().getExpoPushToken()).isNull();
        assertThat(deviceRepository.findById("device-2").orElseThrow().getExpoPushToken()).isEqualTo("token-2");
    }

    private List<ExpoPushMessage> sentMessages() {
        return events.stream(PushDispatchEvent.class)
                .flatMap(event -> event.messages().stream())
                .toList();
    }

    private Cafeteria saveCafeteria(String id, String name, String dinner) {
        Cafeteria cafeteria = Cafeteria.builder()
                .cafeteriaName(name)
                .weekdayBreakfast("07:30 ~ 09:00")
                .weekdayLunch("11:30 ~ 13:30")
                .weekdayDinner(dinner)
                .campus(Campus.SINGWAN)
                .sequence(1)
                .build();
        ReflectionTestUtils.setField(cafeteria, "id", id);
        return entityManager.persist(cafeteria);
    }

    private void saveDevice(String id, String token) {
        entityManager.persist(Device.builder()
                .id(id)
                .campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken(token)
                .build());
    }

    private void saveMenu(Cafeteria cafeteria, MealType mealType, LocalDate date, String menus) {
        entityManager.persist(Menu.builder()
                .cafeteria(cafeteria)
                .mealType(mealType)
                .menuDate(date)
                .menus(menus)
                .build());
    }
}
