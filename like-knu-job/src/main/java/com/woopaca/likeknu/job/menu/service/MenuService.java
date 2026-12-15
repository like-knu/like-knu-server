package com.woopaca.likeknu.job.menu.service;

import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.CafeteriaKey;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.job.menu.dto.MealMessage;
import com.woopaca.likeknu.job.menu.dto.MenuMessage;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.MenuRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 수집한 식단을 DB와 비교해 추가되거나 변경된 메뉴만 저장한다.
 * 한 건의 저장 실패가 나머지 메뉴에 영향을 주지 않도록 하나의 트랜잭션으로 묶지 않고 건별로 저장한다.
 */
@Slf4j
@RequiredArgsConstructor
@Service("jobMenuService")
public class MenuService {

    private final MenuRepository menuRepository;
    private final CafeteriaRepository cafeteriaRepository;

    public void updateMenus(List<MealMessage> mealMessages) {
        List<MealMessage> meals = mealMessages.stream()
                .filter(mealMessage -> !mealMessage.menus().isEmpty())
                .toList();
        if (meals.isEmpty()) {
            return;
        }

        Map<CafeteriaKey, Cafeteria> cafeterias = findCafeterias(meals);
        Map<MenuKey, List<Menu>> savedMenus = findSavedMenus(meals, cafeterias.values());
        meals.forEach(meal -> {
            Cafeteria cafeteria = cafeterias.get(new CafeteriaKey(meal.campus(), meal.cafeteria()));
            if (cafeteria != null) {
                meal.menus().forEach(menuMessage -> updateMenu(cafeteria, meal.mealType(), menuMessage, savedMenus));
            }
        });
    }

    private Map<CafeteriaKey, Cafeteria> findCafeterias(List<MealMessage> meals) {
        Map<CafeteriaKey, List<Cafeteria>> cafeteriasByKey = cafeteriaRepository.findAll()
                .stream()
                .collect(Collectors.groupingBy(CafeteriaKey::from));
        Set<CafeteriaKey> collectedKeys = meals.stream()
                .map(meal -> new CafeteriaKey(meal.campus(), meal.cafeteria()))
                .collect(Collectors.toSet());

        Map<CafeteriaKey, Cafeteria> cafeterias = new HashMap<>();
        collectedKeys.forEach(key -> {
            List<Cafeteria> matched = cafeteriasByKey.getOrDefault(key, List.of());
            if (matched.size() == 1) {
                cafeterias.put(key, matched.get(0));
                return;
            }
            log.error("식단을 저장할 식당을 특정할 수 없습니다. cafeteria = {}, 조회된 식당 수 = {}", key, matched.size());
        });
        return cafeterias;
    }

    private Map<MenuKey, List<Menu>> findSavedMenus(List<MealMessage> meals, Collection<Cafeteria> cafeterias) {
        if (cafeterias.isEmpty()) {
            return Map.of();
        }

        List<LocalDate> dates = meals.stream()
                .flatMap(meal -> meal.menus().stream())
                .map(MenuMessage::date)
                .sorted()
                .toList();
        return menuRepository.findByCafeteriaInAndMenuDateBetween(cafeterias, dates.get(0), dates.get(dates.size() - 1))
                .stream()
                .collect(Collectors.groupingBy(MenuKey::from));
    }

    private void updateMenu(Cafeteria cafeteria, MealType mealType, MenuMessage menuMessage, Map<MenuKey, List<Menu>> savedMenus) {
        List<Menu> menus = savedMenus.get(new MenuKey(cafeteria.getId(), menuMessage.date(), mealType));
        try {
            if (menus == null) {
                menuRepository.save(Menu.builder()
                        .menus(menuMessage.menu())
                        .menuDate(menuMessage.date())
                        .mealType(mealType)
                        .cafeteria(cafeteria)
                        .build());
                return;
            }

            menus.stream()
                    .filter(menu -> !menuMessage.menu().equals(menu.getMenus()))
                    .forEach(menu -> {
                        menu.updateMenus(menuMessage.menu());
                        menuRepository.save(menu);
                    });
        } catch (DataAccessException e) {
            log.error("식단 저장 실패. cafeteria = {}, mealType = {}, menu = {}", cafeteria.getCafeteriaName(), mealType, menuMessage, e);
        }
    }

    private record MenuKey(String cafeteriaId, LocalDate date, MealType mealType) {

        static MenuKey from(Menu menu) {
            return new MenuKey(menu.getCafeteria().getId(), menu.getMenuDate(), menu.getMealType());
        }
    }
}
