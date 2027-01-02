package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.admin.AdminBannerService.BannerForm;
import com.woopaca.likeknu.admin.AdminBannerService.BannerStatus;
import com.woopaca.likeknu.admin.AdminReportService.Action;
import com.woopaca.likeknu.admin.AdminReportService.ContentStatus;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungePost;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungePostRepository;
import com.woopaca.likeknu.repository.LoungeReplyRepository;
import com.woopaca.likeknu.repository.ReleaseVersionRepository;
import com.woopaca.likeknu.service.LoungeService;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import com.woopaca.likeknu.service.lounge.LoungeQuestionSelector;
import com.woopaca.likeknu.service.lounge.LoungeVoteService;
import com.woopaca.likeknu.service.lounge.LoungeReplyPushService;
import com.woopaca.likeknu.service.notification.PushNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

@DataJpaTest
@Import({AdminLinks.class, AdminReportService.class, AdminBannerService.class, AdminVersionService.class,
        LoungeService.class, LoungeContentValidator.class, LoungeQuestionSelector.class, LoungeVoteService.class,
        LoungeReplyPushService.class, PushNotificationService.class})
class AdminServiceTest {

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);

    @MockitoBean
    private SlackClient slackClient;
    @Autowired
    private AdminReportService reportService;
    @Autowired
    private AdminBannerService bannerService;
    @Autowired
    private AdminVersionService versionService;
    @Autowired
    private LoungeService loungeService;
    @Autowired
    private LoungePostRepository postRepository;
    @Autowired
    private LoungeReplyRepository replyRepository;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private ReleaseVersionRepository versionRepository;

    private Long postId;

    @BeforeEach
    void setUp() {
        for (String id : List.of("author", "r1", "r2", "r3", "r4", "r5", "r6")) {
            deviceRepository.save(Device.builder().id(id).campus(Campus.SINGWAN).registeredAt(LocalDateTime.now()).build());
        }
        postId = loungeService.createPost("author", Campus.SINGWAN, null, "학식 줄 길어요").postId();
    }

    @Test
    @DisplayName("자동으로 숨겨진 글을 문제없음으로 처리하면 다시 보이고, 다음 신고 한 번으로는 숨겨지지 않는다")
    void restoresAutoHiddenPost() {
        for (String reporter : List.of("r1", "r2", "r3", "r4", "r5")) {
            report(LoungeReportTargetType.POST, postId, reporter);
        }
        var view = reportService.findLoungeReports(false, FIRST_PAGE).getContent().get(0);
        assertThat(view.status()).isEqualTo(ContentStatus.HIDDEN);
        assertThat(view.reasons()).isEqualTo("욕설\u00a05건");
        assertThat(reportService.countUnhandledLounge()).isEqualTo(1);

        reportService.handleLounge(LoungeReportTargetType.POST, postId, Action.KEEP);
        assertThat(isPostVisible()).isTrue();
        assertThat(reportService.countUnhandledLounge()).isZero();
        assertThat(reportService.findLoungeReports(false, FIRST_PAGE)).isEmpty();
        assertThat(reportService.findLoungeReports(true, FIRST_PAGE)).hasSize(1);

        report(LoungeReportTargetType.POST, postId, "r6");
        assertThat(isPostVisible()).isTrue();
        assertThat(reportService.findLoungeReports(false, FIRST_PAGE).getContent().get(0).reportCount()).isEqualTo(6);
        verify(slackClient, atLeastOnce()).sendMessageAsync(contains("/admin/reports|"), eq(SlackChannels.REPORT));
    }

    @Test
    @DisplayName("신고가 적어도 어드민에서 글을 숨기거나 답글을 삭제할 수 있고, 원글이 함께 보인다")
    void hidesPostAndDeletesReply() {
        Long replyId = loungeService.createReply(postId, "r1", Campus.CHEONAN, "이상한 답글").replyId();
        report(LoungeReportTargetType.REPLY, replyId, "r2");
        report(LoungeReportTargetType.POST, postId, "r2");
        assertThat(reportService.countUnhandledLounge()).isEqualTo(2);
        assertThat(reportService.findLoungeReports(false, FIRST_PAGE).getContent())
                .extracting(AdminReportService.LoungeReportView::context)
                .containsExactly(null, "학식 줄 길어요");

        reportService.handleLounge(LoungeReportTargetType.REPLY, replyId, Action.DELETE);
        assertThat(replyRepository.findById(replyId).orElseThrow().isDeleted()).isTrue();
        assertThat(isPostVisible()).isTrue();

        reportService.handleLounge(LoungeReportTargetType.POST, postId, Action.HIDE);
        assertThat(isPostVisible()).isFalse();
        assertThat(postRepository.findById(postId).map(LoungePost::isDeleted)).contains(false);
        assertThat(reportService.countUnhandledLounge()).isZero();
    }

    @Test
    @DisplayName("배너를 등록하고 끄고 고칠 수 있으며, 잘못 입력하면 저장하지 않는다")
    void managesBanners() {
        LocalDateTime now = LocalDateTime.now();
        bannerService.create(new BannerForm(" 제목 ", "내용", " ", "", now.minusHours(1), now.plusDays(1)));
        var created = bannerService.findShowing().get(0).banner();
        assertThat(created.getTitle()).isEqualTo("제목");
        assertThat(created.getLinkPath()).isNull();
        assertThat(created.getMinAppVersion()).isNull();

        bannerService.changeActive(created.getId(), false);
        assertThat(bannerService.findAll().get(0).status()).isEqualTo(BannerStatus.OFF);

        List.of(new BannerForm("", "내용", null, null, now, now.plusDays(1)),
                new BannerForm("제목", "내용", "https://example.com", null, now, now.plusDays(1)),
                new BannerForm("제목", "내용", "//example.com", null, now, now.plusDays(1)),
                new BannerForm("제목", "내용", null, "7.1", now, now.plusDays(1)),
                new BannerForm("제목", "내용", null, null, now, now)
        ).forEach(form -> assertThatThrownBy(() -> bannerService.update(created.getId(), form))
                .isInstanceOf(BusinessException.class));
        assertThat(bannerService.getForm(created.getId()).title()).isEqualTo("제목");
    }

    @Test
    @DisplayName("지금보다 높은 버전만 등록할 수 있고, 같은 날 등록해도 마지막 버전을 알리며, 취소하면 앞 버전으로 돌아간다")
    void managesVersions() {
        LocalDate today = LocalDate.of(2026, 12, 24);
        versionService.registerAt("7.9.0", today);
        versionService.registerAt("7.10.0", today);
        assertThat(versionRepository.findLatestVersion().getVersion()).isEqualTo("7.10.0");

        for (String version : List.of("7.10.0", "7.9.9", "8.0", "v8.0.0", "100.100.1", "")) {
            assertThatThrownBy(() -> versionService.registerAt(version, today)).isInstanceOf(BusinessException.class);
        }

        versionService.cancel(versionRepository.findLatestVersion().getId());
        assertThat(versionRepository.findLatestVersion().getVersion()).isEqualTo("7.9.0");
        assertThatThrownBy(() -> versionService.cancel(versionRepository.findLatestVersion().getId()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("원글이 숨겨진 답글은 앱에 보이는 것으로 표시하지 않는다")
    void showsReplyOfHiddenPost() {
        Long replyId = loungeService.createReply(postId, "r1", Campus.CHEONAN, "답글").replyId();
        report(LoungeReportTargetType.REPLY, replyId, "r2");
        reportService.handleLounge(LoungeReportTargetType.POST, postId, Action.HIDE);

        assertThat(reportService.findLoungeReports(false, FIRST_PAGE).getContent())
                .extracting(AdminReportService.LoungeReportView::status)
                .containsExactly(ContentStatus.POST_HIDDEN);
    }

    @Test
    @DisplayName("신고 사유와 글 내용으로 Slack에 가짜 링크를 만들 수 없다")
    void escapesSlackMessage() {
        Long id = loungeService.createPost("r1", Campus.SINGWAN, null, "<!channel> 보세요").postId();
        loungeService.reportContent("r2", LoungeReportTargetType.POST, id, "<https://evil.test|어드민에서 처리하기>");

        verify(slackClient).sendMessageAsync(argThat(message -> message.contains("&lt;!channel&gt;")
                && message.contains("&lt;https://evil.test") && !message.contains("<https://evil.test")), eq(SlackChannels.REPORT));
    }

    @Test
    @DisplayName("로그인을 10번 실패한 곳만 5분 동안 막고, 여러 곳에서 100번 실패하면 모두 막는다")
    void locksLogin() {
        AdminLoginGuard guard = new AdminLoginGuard();
        Instant now = Instant.now();
        fail(guard, "a", 9, now);
        guard.reset("a");
        fail(guard, "a", 1, now);
        assertThat(guard.isLockedAt("a", now)).isFalse();

        fail(guard, "a", 9, now);
        assertThat(guard.isLockedAt("a", now)).isTrue();
        assertThat(guard.isLockedAt("admin", now)).isFalse();
        assertThat(guard.isLockedAt("a", now.plus(AdminLoginGuard.LOCK_DURATION))).isFalse();

        for (int i = 0; i < 81; i++) {
            fail(guard, "fake-" + i, 1, now);
        }
        assertThat(guard.isLockedAt("admin", now)).isTrue();
        assertThat(guard.isLockedAt("admin", now.plus(AdminLoginGuard.LOCK_DURATION))).isFalse();
    }

    private static void fail(AdminLoginGuard guard, String client, int count, Instant now) {
        for (int i = 0; i < count; i++) {
            guard.recordFailureAt(client, now);
        }
    }

    private void report(LoungeReportTargetType type, Long id, String reporter) {
        loungeService.reportContent(reporter, type, id, "욕설");
    }

    private boolean isPostVisible() {
        return loungeService.getFeed(Campus.SINGWAN, "r1").posts().stream().anyMatch(post -> post.postId().equals(postId));
    }
}
