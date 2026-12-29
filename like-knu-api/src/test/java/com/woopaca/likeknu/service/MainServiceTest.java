package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.banner.HomeBannerResponse;
import com.woopaca.likeknu.controller.dto.schedule.MainScheduleResponse;
import com.woopaca.likeknu.entity.AcademicCalendar;
import com.woopaca.likeknu.entity.HomeBanner;
import com.woopaca.likeknu.repository.AcademicCalendarRepository;
import com.woopaca.likeknu.repository.HomeBannerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(MainService.class)
class MainServiceTest {

    @Autowired
    private MainService mainService;
    @Autowired
    private HomeBannerRepository homeBannerRepository;
    @Autowired
    private AcademicCalendarRepository academicCalendarRepository;

    @Test
    @DisplayName("노출 중인 배너만 늦게 시작한 순서로 보여주고, 시작일이 같으면 나중에 등록한 배너가 먼저 나온다")
    void ordersActiveBannersByStartsAt() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime yesterday = now.minusDays(1);
        LocalDateTime tomorrow = now.plusDays(1);
        save("방금 시작", yesterday, tomorrow, true);
        save("오래전 시작", now.minusDays(30), tomorrow, true);
        save("방금 시작, 나중에 등록", yesterday, tomorrow, true);
        save("시작 전", tomorrow, now.plusDays(2), true);
        save("종료", now.minusDays(2), yesterday, true);
        save("꺼짐", yesterday, tomorrow, false);

        assertThat(mainService.getActiveHomeBanners()).extracting(HomeBannerResponse::title)
                .containsExactly("방금 시작, 나중에 등록", "방금 시작", "오래전 시작");
    }

    @Test
    @DisplayName("학사일정은 진행 중인 일정을 먼저 끝나는 순으로, 다가오는 일정을 먼저 시작하는 순으로 4개까지 보여준다")
    void returnsUpcomingSchedules() {
        LocalDate today = LocalDate.now();
        saveSchedule("끝남", today.minusDays(3), today.minusDays(1));
        saveSchedule("다섯 번째", today.plusDays(90), today.plusDays(90));
        saveSchedule("먼 일정", today.plusDays(60), today.plusDays(61));
        saveSchedule("오래 진행 중", today.minusDays(40), today.plusDays(40));
        saveSchedule("오늘 끝남", today.minusDays(1), today);
        saveSchedule("다음 주", today.plusDays(7), today.plusDays(7));

        assertThat(mainService.getScheduleResponse()).extracting(MainScheduleResponse::scheduleContents)
                .containsExactly("오늘 끝남", "오래 진행 중", "다음 주", "먼 일정");
    }

    @Test
    @DisplayName("진행 중인 일정이 많아도 다가오는 일정을 2개 보여주고, 다가오는 일정이 없으면 진행 중인 일정으로 채운다")
    void keepsRoomForUpcomingSchedules() {
        LocalDate today = LocalDate.now();
        for (int i = 1; i <= 5; i++) {
            saveSchedule("진행 중 " + i, today.minusDays(30), today.plusDays(i * 10));
        }

        assertThat(mainService.getScheduleResponse()).extracting(MainScheduleResponse::scheduleContents)
                .containsExactly("진행 중 1", "진행 중 2", "진행 중 3", "진행 중 4");

        saveSchedule("내일", today.plusDays(1), today.plusDays(1));
        saveSchedule("모레", today.plusDays(2), today.plusDays(2));

        assertThat(mainService.getScheduleResponse()).extracting(MainScheduleResponse::scheduleContents)
                .containsExactly("진행 중 1", "진행 중 2", "내일", "모레");
    }

    private void saveSchedule(String contents, LocalDate startDate, LocalDate endDate) {
        academicCalendarRepository.save(AcademicCalendar.builder()
                .contents(contents).startDate(startDate).endDate(endDate).build());
    }

    private void save(String title, LocalDateTime startsAt, LocalDateTime endsAt, boolean active) {
        homeBannerRepository.save(HomeBanner.builder().title(title).body("본문")
                .startsAt(startsAt).endsAt(endsAt).active(active).build());
    }
}
