package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.controller.dto.announcement.MainAnnouncementsResponse;
import com.woopaca.likeknu.controller.dto.banner.HomeBannerResponse;
import com.woopaca.likeknu.controller.dto.menu.MainMenuResponse;
import com.woopaca.likeknu.controller.dto.menu.MainMenuResponseV2;
import com.woopaca.likeknu.controller.dto.schedule.MainScheduleResponse;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import com.woopaca.likeknu.repository.HomeBannerRepository;
import com.woopaca.likeknu.repository.MenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class MainService {

    private static final int MAX_SCHEDULES = 4;
    private static final int MIN_UPCOMING_SCHEDULES = 2;

    private final AnnouncementRepository announcementRepository;
    private final MenuRepository menuRepository;
    private final CafeteriaRepository cafeteriaRepository;
    private final AcademicCalendarRepository academicCalendarRepository;
    private final HomeBannerRepository homeBannerRepository;

    public List<MainAnnouncementsResponse> getAnnouncementsResponse(Campus campus) {
        List<Campus> campusList = List.of(Campus.ALL, campus);

        Sort sort = Sort.by(Order.desc("announcementDate"), Order.desc("collectedAt"));
        List<Announcement> getAnnouncements =
                announcementRepository.findTop4ByCampusInAndCategory(campusList, Category.STUDENT_NEWS, sort);

        return getAnnouncements.stream()
                .map(MainAnnouncementsResponse::of)
                .collect(Collectors.toList());
    }

    public List<MainMenuResponse> getMenuResponse(Campus campus) {
        LocalDateTime now = LocalDateTime.now();
        return cafeteriaRepository.findByCampus(campus)
                .stream()
                .sorted(Comparator.comparing(Cafeteria::getSequence))
                .map(cafeteria -> {
                    MealType mealType = cafeteria.getCurrentMealType(now);
                    return MainMenuResponse.of(cafeteria, mealType, findMenus(cafeteria, mealType, now.toLocalDate()));
                })
                .toList();
    }

    public List<MainMenuResponseV2> getMenuResponseV2(Campus campus) {
        LocalDateTime now = LocalDateTime.now();
        return cafeteriaRepository.findByCampus(campus)
                .stream()
                .sorted(Comparator.comparing(Cafeteria::getSequence))
                .map(cafeteria -> {
                    MealType mealType = cafeteria.getCurrentMealType(now);
                    LocalDate today = now.toLocalDate();
                    return MainMenuResponseV2.of(cafeteria, mealType,
                            cafeteria.getOperatingTime(mealType, today), findMenus(cafeteria, mealType, today), today);
                })
                .toList();
    }

    private String findMenus(Cafeteria cafeteria, MealType mealType, LocalDate date) {
        return menuRepository.findByCafeteriaAndMenuDate(cafeteria, date)
                .stream()
                .filter(menu -> menu.getMealType().equals(mealType))
                .findAny()
                .map(Menu::getMenus)
                .orElse(null);
    }

    public List<MainScheduleResponse> getScheduleResponse() {
        LocalDate today = LocalDate.now();
        List<AcademicCalendar> ongoing = academicCalendarRepository
                .findTop4ByStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByEndDateAscStartDateAsc(today, today);
        List<AcademicCalendar> upcoming = academicCalendarRepository
                .findTop4ByStartDateAfterOrderByStartDateAscEndDateAsc(today);

        // 진행 중인 긴 일정이 많아도 다가오는 일정이 밀려나지 않게 자리를 남겨 둔다.
        int upcomingCount = Math.min(upcoming.size(), Math.max(MIN_UPCOMING_SCHEDULES, MAX_SCHEDULES - ongoing.size()));
        int ongoingCount = Math.min(ongoing.size(), MAX_SCHEDULES - upcomingCount);

        return Stream.concat(ongoing.stream().limit(ongoingCount), upcoming.stream().limit(upcomingCount))
                .map(MainScheduleResponse::of)
                .collect(Collectors.toList());
    }

    public List<HomeBannerResponse> getActiveHomeBanners() {
        LocalDateTime now = LocalDateTime.now();
        return homeBannerRepository
                .findAllByActiveTrueAndStartsAtLessThanEqualAndEndsAtGreaterThanEqualOrderByStartsAtDescIdDesc(now, now)
                .stream()
                .map(HomeBannerResponse::of)
                .collect(Collectors.toList());
    }
}
