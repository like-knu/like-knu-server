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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MenuServiceTest {

    private final CafeteriaRepository cafeteriaRepository = mock(CafeteriaRepository.class);
    private final MenuRepository menuRepository = mock(MenuRepository.class);
    private MenuService menuService;

    private final Cafeteria cheonanStudentCafeteria = Cafeteria.builder()
            .campus(Campus.CHEONAN)
            .cafeteriaName("학생식당")
            .weekdayLunch("11:30~13:30")
            .build();

    @BeforeEach
    void setUp() {
        when(cafeteriaRepository.findAll()).thenReturn(List.of(cheonanStudentCafeteria));
        when(menuRepository.findByCafeteriaInAndMenuDateBetween(any(), any(), any())).thenReturn(List.of());

        menuService = new MenuService(menuRepository, cafeteriaRepository);
    }

    @Test
    @DisplayName("저장에 실패한 메뉴는 다음 수집 때 다시 저장한다")
    void retrySaveAfterFailure() {
        MealMessage mealMessage = MealMessage.builder()
                .campus(Campus.CHEONAN)
                .cafeteria("학생식당")
                .mealType(MealType.LUNCH)
                .menus(List.of(new MenuMessage(LocalDate.of(2026, 11, 5), "팽이장국 주꾸미볶음", "LUNCH")))
                .build();
        when(menuRepository.save(any(Menu.class)))
                .thenThrow(new DataAccessResourceFailureException("일시적인 DB 오류"))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // 1회차 수집: DB 저장 실패
        menuService.updateMenus(List.of(mealMessage));

        // 2회차 수집(10분 뒤): 같은 메뉴의 저장을 다시 시도
        menuService.updateMenus(List.of(mealMessage));

        verify(menuRepository, times(2)).save(any(Menu.class));
    }
}
