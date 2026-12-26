package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.banner.HomeBannerResponse;
import com.woopaca.likeknu.entity.HomeBanner;
import com.woopaca.likeknu.repository.HomeBannerRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(MainService.class)
class MainServiceTest {

    @Autowired
    private MainService mainService;
    @Autowired
    private HomeBannerRepository homeBannerRepository;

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

    private void save(String title, LocalDateTime startsAt, LocalDateTime endsAt, boolean active) {
        homeBannerRepository.save(HomeBanner.builder().title(title).body("본문")
                .startsAt(startsAt).endsAt(endsAt).active(active).build());
    }
}
