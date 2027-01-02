package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.menu.CafeteriaMealListResponse;
import com.woopaca.likeknu.controller.dto.menu.MealListResponse;
import com.woopaca.likeknu.controller.dto.menu.MenuRatingStatusResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.entity.MenuRating;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.MenuRatingRepository;
import com.woopaca.likeknu.repository.MenuRatingRepository.GivenRating;
import com.woopaca.likeknu.repository.MenuRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class MenuRatingService {

    private static final int MIN_RATING = 1;
    private static final int MAX_RATING = 5;

    private final MenuRatingRepository menuRatingRepository;
    private final DeviceRepository deviceRepository;
    private final MenuRepository menuRepository;

    public MenuRatingService(MenuRatingRepository menuRatingRepository, DeviceRepository deviceRepository,
                             MenuRepository menuRepository) {
        this.menuRatingRepository = menuRatingRepository;
        this.deviceRepository = deviceRepository;
        this.menuRepository = menuRepository;
    }

    /** 앱을 처음 켠 직후처럼 아직 등록되지 않은 기기에는 내 별점 없이 평균만 보여준다. */
    public MenuRatingStatusResponse getMenuRatingStatus(String menuId, String deviceId) {
        return toStatus(findMenu(menuId), deviceId);
    }

    /** 식단에 메뉴별 별점을 담는다. 메뉴 수와 관계없이 별점을 한 번에 조회한다. */
    public List<CafeteriaMealListResponse> addRatings(List<CafeteriaMealListResponse> cafeteriaMeals, String deviceId) {
        List<String> menuIds = cafeteriaMeals.stream()
                .flatMap(cafeteriaMeal -> cafeteriaMeal.meals().stream())
                .map(MealListResponse::menuId)
                .filter(Objects::nonNull)
                .toList();
        if (menuIds.isEmpty()) {
            return cafeteriaMeals;
        }

        Map<String, List<GivenRating>> ratings = menuRatingRepository.findGivenRatings(menuIds)
                .stream()
                .collect(Collectors.groupingBy(GivenRating::getMenuId));
        return cafeteriaMeals.stream()
                .map(cafeteriaMeal -> cafeteriaMeal.withMeals(cafeteriaMeal.meals()
                        .stream()
                        .map(meal -> meal.menuId() == null ? meal
                                : meal.withRating(toStatus(ratings.getOrDefault(meal.menuId(), List.of()), deviceId)))
                        .toList()))
                .toList();
    }

    /** 별점을 저장한다. 같은 요청이 여러 번 들어와도 결과가 같다. */
    @Transactional
    public MenuRatingStatusResponse updateRating(String menuId, String deviceId, int rating) {
        validateRating(rating);
        Device device = lockDevice(deviceId);
        Menu menu = findMenu(menuId);

        menuRatingRepository.findByMenuAndDevice(menu, device)
                .ifPresentOrElse(existing -> existing.changeRating(rating), () -> saveRating(menu, device, rating));
        return toStatus(menu, deviceId);
    }

    /** 별점을 취소한다. 이미 취소했으면 그대로 둔다. */
    @Transactional
    public MenuRatingStatusResponse deleteRating(String menuId, String deviceId) {
        Device device = lockDevice(deviceId);
        Menu menu = findMenu(menuId);

        menuRatingRepository.findByMenuAndDevice(menu, device)
                .ifPresent(menuRatingRepository::delete);
        return toStatus(menu, deviceId);
    }

    /** 별점을 저장하되, 이미 준 별점과 같으면 취소한다. 저장과 취소를 구분해 보내지 않는 이전 버전 앱에서 쓴다. */
    @Transactional
    public MenuRatingStatusResponse toggleRating(String menuId, String deviceId, int rating) {
        validateRating(rating);
        Device device = lockDevice(deviceId);
        Menu menu = findMenu(menuId);

        menuRatingRepository.findByMenuAndDevice(menu, device)
                .ifPresentOrElse(existing -> toggleOrChange(existing, rating), () -> saveRating(menu, device, rating));
        return toStatus(menu, deviceId);
    }

    private void toggleOrChange(MenuRating existing, int rating) {
        if (existing.getRating() == rating) {
            menuRatingRepository.delete(existing);
            return;
        }
        existing.changeRating(rating);
    }

    private void saveRating(Menu menu, Device device, int rating) {
        menuRatingRepository.save(MenuRating.builder()
                .rating(rating)
                .menu(menu)
                .device(device)
                .build());
    }

    private MenuRatingStatusResponse toStatus(Menu menu, String deviceId) {
        return toStatus(menuRatingRepository.findGivenRatings(List.of(menu.getId())), deviceId);
    }

    private static MenuRatingStatusResponse toStatus(List<GivenRating> ratings, String deviceId) {
        double averageRating = ratings.stream()
                .mapToInt(GivenRating::getRating)
                .average()
                .orElse(0.0);
        Integer ownRating = ratings.stream()
                .filter(rating -> rating.getDeviceId().equals(deviceId))
                .findAny()
                .map(GivenRating::getRating)
                .orElse(null);
        return new MenuRatingStatusResponse(averageRating, ratings.size(), ownRating);
    }

    private void validateRating(int rating) {
        if (rating < MIN_RATING || rating > MAX_RATING) {
            throw new BusinessException(String.format("별점은 %d점부터 %d점까지 줄 수 있어요.", MIN_RATING, MAX_RATING));
        }
    }

    /**
     * 같은 기기의 별점 요청이 겹치면 이미 지운 별점을 또 지우거나 같은 별점을 두 번 저장하려다 실패하므로 차례로 처리한다.
     * 앞 요청의 결과를 읽을 수 있도록 트랜잭션에서 가장 먼저 호출해야 한다.
     */
    private Device lockDevice(String deviceId) {
        return deviceRepository.findByIdForUpdate(deviceId)
                .orElseThrow(() -> new BusinessException(String.format("device does not exist [%s]", deviceId)));
    }

    private Menu findMenu(String menuId) {
        return menuRepository.findById(menuId)
                .orElseThrow(() -> new BusinessException(String.format("menu does not exist [%s]", menuId)));
    }
}
