package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.entity.HomeBanner;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.HomeBannerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminBannerService {

    private static final int MAX_TITLE_LENGTH = 50;
    private static final int MAX_BODY_LENGTH = 200;
    private static final int MAX_LINK_LENGTH = 200;
    private static final Pattern VERSION = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){2}");

    private final HomeBannerRepository bannerRepository;

    public List<BannerView> findAll() {
        LocalDateTime now = LocalDateTime.now();
        return bannerRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .map(banner -> new BannerView(banner, statusOf(banner, now)))
                .toList();
    }

    public List<BannerView> findShowing() {
        return findAll().stream()
                .filter(banner -> banner.status() == BannerStatus.SHOWING)
                .toList();
    }

    public BannerForm getForm(Long id) {
        HomeBanner banner = find(id);
        return new BannerForm(banner.getTitle(), banner.getBody(), banner.getLinkPath(), banner.getMinAppVersion(),
                banner.getStartsAt(), banner.getEndsAt());
    }

    @Transactional
    public void create(BannerForm form) {
        BannerForm valid = validate(form);
        bannerRepository.save(HomeBanner.builder()
                .title(valid.title())
                .body(valid.body())
                .linkPath(valid.linkPath())
                .minAppVersion(valid.minAppVersion())
                .startsAt(valid.startsAt())
                .endsAt(valid.endsAt())
                .active(true)
                .build());
    }

    @Transactional
    public void update(Long id, BannerForm form) {
        BannerForm valid = validate(form);
        find(id).update(valid.title(), valid.body(), valid.linkPath(), valid.minAppVersion(),
                valid.startsAt(), valid.endsAt());
    }

    @Transactional
    public void changeActive(Long id, boolean active) {
        find(id).changeActive(active);
    }

    private HomeBanner find(Long id) {
        return bannerRepository.findById(id)
                .orElseThrow(() -> new BusinessException("배너를 찾을 수 없어요."));
    }

    private static BannerForm validate(BannerForm form) {
        String title = strip(form.title());
        String body = strip(form.body());
        String linkPath = strip(form.linkPath());
        String minAppVersion = strip(form.minAppVersion());
        if (title == null || title.length() > MAX_TITLE_LENGTH) {
            throw new BusinessException(String.format("제목을 %d자 이하로 입력해 주세요.", MAX_TITLE_LENGTH));
        }
        if (body == null || body.length() > MAX_BODY_LENGTH) {
            throw new BusinessException(String.format("내용을 %d자 이하로 입력해 주세요.", MAX_BODY_LENGTH));
        }
        // 앱 안의 화면만 열 수 있다.
        if (linkPath != null && (!linkPath.startsWith("/") || linkPath.startsWith("//") || linkPath.length() > MAX_LINK_LENGTH)) {
            throw new BusinessException("열 화면은 /lounge처럼 /로 시작하는 주소로 입력해 주세요.");
        }
        if (minAppVersion != null && !VERSION.matcher(minAppVersion).matches()) {
            throw new BusinessException("최소 앱 버전은 7.0.1처럼 입력해 주세요.");
        }
        if (form.startsAt() == null || form.endsAt() == null || !form.endsAt().isAfter(form.startsAt())) {
            throw new BusinessException("종료 시각을 시작 시각보다 늦게 정해 주세요.");
        }
        return new BannerForm(title, body, linkPath, minAppVersion, form.startsAt(), form.endsAt());
    }

    private static String strip(String value) {
        return StringUtils.hasText(value) ? value.strip() : null;
    }

    private static BannerStatus statusOf(HomeBanner banner, LocalDateTime now) {
        if (banner.getEndsAt().isBefore(now)) {
            return BannerStatus.ENDED;
        }
        if (!banner.isActive()) {
            return BannerStatus.OFF;
        }
        return banner.getStartsAt().isAfter(now) ? BannerStatus.SCHEDULED : BannerStatus.SHOWING;
    }

    public enum BannerStatus {
        SHOWING("노출 중"), SCHEDULED("예약됨"), OFF("꺼짐"), ENDED("종료됨");

        private final String description;

        BannerStatus(String description) {
            this.description = description;
        }

        public String getDescription() {
            return description;
        }
    }

    public record BannerView(HomeBanner banner, BannerStatus status) {
    }

    public record BannerForm(String title, String body, String linkPath, String minAppVersion,
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startsAt,
                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endsAt) {
    }
}
