package com.woopaca.likeknu.controller;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.service.MenuRatingService;
import com.woopaca.likeknu.service.MenuService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("식단 조회 API 테스트")
@DataJpaTest
@Import({MenuControllerV2.class, MenuService.class, MenuRatingService.class, MenuControllerV2Test.ClockConfig.class})
class MenuControllerV2Test {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    @TestConfiguration
    static class ClockConfig {

        @Bean
        Clock fixedClock() {
            ZoneId seoul = ZoneId.of("Asia/Seoul");
            return Clock.fixed(TODAY.atTime(12, 0).atZone(seoul).toInstant(), seoul);
        }
    }

    @Autowired
    private MenuControllerV2 menuController;
    @Autowired
    private MenuRatingService menuRatingService;
    @Autowired
    private CafeteriaRepository cafeteriaRepository;
    @Autowired
    private TestEntityManager entityManager;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(menuController).build();

        Cafeteria cafeteria = Cafeteria.builder()
                .campus(Campus.CHEONAN)
                .cafeteriaName("학생식당")
                .weekdayLunch("11:30~13:30")
                .weekdayDinner("17:00~18:30")
                .build();
        ReflectionTestUtils.setField(cafeteria, "id", "cafeteria-1");
        cafeteria = cafeteriaRepository.save(cafeteria);
        String menuId = entityManager.persistAndFlush(Menu.builder()
                .menus("쌀밥 된장찌개")
                .mealType(MealType.LUNCH)
                .menuDate(TODAY)
                .cafeteria(cafeteria)
                .build()).getId();
        entityManager.persistAndFlush(Device.builder()
                .id("device-1")
                .campus(Campus.CHEONAN)
                .registeredAt(LocalDateTime.now())
                .build());
        menuRatingService.updateRating(menuId, "device-1", 4);
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("기기를 알려주면 메뉴의 별점을 함께 주고, 등록된 메뉴가 없는 끼니에는 담지 않는다")
    void includesRatings() throws Exception {
        mockMvc.perform(get("/api/v2/menus").param("cafeteriaId", "cafeteria-1").param("deviceId", "device-1"))
                .andExpectAll(
                        status().isOk(),
                        jsonPath("$.data.body[0].meals[0].menus").value("쌀밥 된장찌개"),
                        jsonPath("$.data.body[0].meals[0].rating.averageRating").value(4.0),
                        jsonPath("$.data.body[0].meals[0].rating.ratingCount").value(1),
                        jsonPath("$.data.body[0].meals[0].rating.ownRating").value(4),
                        jsonPath("$.data.body[0].meals[1].mealType").value("저녁"),
                        jsonPath("$.data.body[0].meals[1].rating").doesNotHaveJsonPath()
                );
    }

    @Test
    @DisplayName("기기를 알려주지 않는 이전 버전 앱의 응답에는 별점이 없다")
    void omitsRatingsForOldApp() throws Exception {
        mockMvc.perform(get("/api/v2/menus").param("cafeteriaId", "cafeteria-1").param("campus", "CHEONAN"))
                .andExpectAll(
                        status().isOk(),
                        jsonPath("$.data.body[0].meals[0].menus").value("쌀밥 된장찌개"),
                        jsonPath("$.data.body[0].meals[0].rating").doesNotHaveJsonPath()
                );
    }
}
