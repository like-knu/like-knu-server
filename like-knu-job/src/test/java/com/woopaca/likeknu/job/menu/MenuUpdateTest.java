package com.woopaca.likeknu.job.menu;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.job.menu.dto.MealMessage;
import com.woopaca.likeknu.job.menu.dto.MenuMessage;
import com.woopaca.likeknu.job.menu.service.MenuService;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.MenuRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * 운영 환경처럼 트랜잭션 없이 호출되는 상황을 검증한다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
class MenuUpdateTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 14);

    @SpringBootApplication
    @EntityScan(basePackageClasses = Cafeteria.class)
    @EnableJpaRepositories(basePackageClasses = CafeteriaRepository.class)
    static class TestConfig {
    }

    @Autowired
    private CafeteriaRepository cafeteriaRepository;

    @Autowired
    private MenuRepository menuRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private MenuService menuService;

    @BeforeEach
    void setUp() {
        menuService = new MenuService(menuRepository, cafeteriaRepository);
        saveCafeteria("cafeteria_1", "생활관식당");
        saveCafeteria("cafeteria_2", "학생식당");
    }

    @AfterEach
    void tearDown() {
        menuRepository.deleteAll();
        cafeteriaRepository.deleteAll();
    }

    @Test
    @DisplayName("메뉴가 A → B → A로 바뀌어도 기존 행에 그대로 반영한다")
    void updateBackToPreviousMenu() {
        menuService.updateMenus(List.of(lunch("생활관식당", "A", 1)));
        String menuId = menuRepository.findAll().get(0).getId();

        menuService.updateMenus(List.of(lunch("생활관식당", "B", 1)));
        assertThat(menuRepository.findAll()).extracting(Menu::getMenus).containsExactly("B");

        menuService.updateMenus(List.of(lunch("생활관식당", "A", 1)));
        assertThat(menuRepository.findAll()).extracting(Menu::getId, Menu::getMenus)
                .containsExactly(tuple(menuId, "A"));
    }

    @Test
    @DisplayName("변경된 메뉴가 없으면 식당 수와 날짜 수에 관계없이 쿼리를 2번만 실행한다")
    void queryCountWithoutChanges() {
        List<MealMessage> meals = List.of(lunch("생활관식당", "A", 14), lunch("학생식당", "B", 14));
        menuService.updateMenus(meals);
        assertThat(menuRepository.count()).isEqualTo(28);

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        menuService.updateMenus(meals);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("DB에 없는 식당이 섞여 있어도 나머지 식당의 메뉴는 저장한다")
    void unknownCafeteria() {
        menuService.updateMenus(List.of(lunch("없는식당", "A", 1), lunch("학생식당", "B", 1)));

        assertThat(menuRepository.findAll()).extracting(Menu::getMenus).containsExactly("B");
    }

    @Test
    @DisplayName("일부 메뉴의 저장에 실패해도 나머지 메뉴는 저장한다")
    void isolateSaveFailure() {
        menuService.updateMenus(List.of(lunch("생활관식당", "A".repeat(300), 1), lunch("학생식당", "B", 1)));

        assertThat(menuRepository.findAll()).extracting(Menu::getMenus).containsExactly("B");
    }

    private void saveCafeteria(String id, String name) {
        Cafeteria cafeteria = Cafeteria.builder().campus(Campus.CHEONAN).cafeteriaName(name).build();
        ReflectionTestUtils.setField(cafeteria, "id", id);
        cafeteriaRepository.save(cafeteria);
    }

    private MealMessage lunch(String cafeteria, String menu, int days) {
        return MealMessage.builder()
                .campus(Campus.CHEONAN)
                .cafeteria(cafeteria)
                .mealType(MealType.LUNCH)
                .menus(IntStream.range(0, days)
                        .mapToObj(day -> new MenuMessage(DATE.plusDays(day), menu, "LUNCH"))
                        .toList())
                .build();
    }
}
