package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.controller.dto.menu.MenuRatingRequest;
import com.woopaca.likeknu.controller.dto.menu.MenuRatingStatusResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.MenuRatingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import(MenuRatingService.class)
class MenuRatingServiceTest {

    @Autowired
    private MenuRatingService menuRatingService;
    @Autowired
    private MenuRatingRepository menuRatingRepository;
    @Autowired
    private TestEntityManager entityManager;

    private String menuId;

    @BeforeEach
    void setUp() {
        saveDevice("device-1", null);
        saveDevice("device-2", null);
        menuId = entityManager.persistAndFlush(Menu.builder()
                .menus("쌀밥 된장찌개")
                .mealType(MealType.LUNCH)
                .menuDate(LocalDate.of(2026, 12, 23))
                .build()).getId();
    }

    @Test
    @DisplayName("같은 별점을 여러 번 저장해도 취소되지 않고, 다른 별점을 저장하면 바뀐다")
    void updateIsIdempotent() {
        menuRatingService.updateRating(menuId, "device-1", 4);
        assertThat(menuRatingService.updateRating(menuId, "device-1", 4))
                .isEqualTo(new MenuRatingStatusResponse(4.0, 1, 4));
        assertThat(menuRatingService.updateRating(menuId, "device-1", 2))
                .isEqualTo(new MenuRatingStatusResponse(2.0, 1, 2));
    }

    @Test
    @DisplayName("여러 번 취소해도 실패하지 않고, 다른 기기의 별점은 그대로 둔다")
    void deleteIsIdempotent() {
        menuRatingService.updateRating(menuId, "device-1", 4);
        menuRatingService.updateRating(menuId, "device-2", 5);

        menuRatingService.deleteRating(menuId, "device-1");
        assertThat(menuRatingService.deleteRating(menuId, "device-1"))
                .isEqualTo(new MenuRatingStatusResponse(5.0, 1, null));
    }

    @Test
    @DisplayName("이전 버전 앱의 요청은 같은 별점을 다시 보내면 취소한다")
    void togglesForOldApp() {
        assertThat(new MenuRatingRequest("device-1", 4, null).isToggle()).isTrue();
        assertThat(new MenuRatingRequest("device-1", 4, false).isToggle()).isFalse();

        assertThat(menuRatingService.toggleRating(menuId, "device-1", 4).ownRating()).isEqualTo(4);
        assertThat(menuRatingService.toggleRating(menuId, "device-1", 3).ownRating()).isEqualTo(3);
        assertThat(menuRatingService.toggleRating(menuId, "device-1", 3).ownRating()).isNull();
        assertThat(menuRatingRepository.count()).isZero();
    }

    @Test
    @DisplayName("등록되지 않은 기기는 평균 별점을 볼 수 있지만 별점을 줄 수는 없다")
    void unregisteredDevice() {
        menuRatingService.updateRating(menuId, "device-1", 4);

        assertThat(menuRatingService.getMenuRatingStatus(menuId, "unknown"))
                .isEqualTo(new MenuRatingStatusResponse(4.0, 1, null));
        assertThatThrownBy(() -> menuRatingService.updateRating(menuId, "unknown", 4))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("별점은 1점부터 5점까지만 줄 수 있다")
    void rejectsInvalidRating() {
        assertThatThrownBy(() -> menuRatingService.updateRating(menuId, "device-1", 0))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> menuRatingService.toggleRating(menuId, "device-1", 6))
                .isInstanceOf(BusinessException.class);
    }

    private void saveDevice(String id, String token) {
        entityManager.persist(Device.builder()
                .id(id)
                .campus(Campus.SINGWAN)
                .registeredAt(LocalDateTime.now())
                .expoPushToken(token)
                .build());
    }
}
