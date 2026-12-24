package com.woopaca.likeknu.service.traystacking;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeFilterRuleType;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungeFilterRule;
import com.woopaca.likeknu.entity.TrayStackingPlayer;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungeFilterRuleRepository;
import com.woopaca.likeknu.repository.TrayStackingPlayerRepository;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import com.woopaca.likeknu.service.lounge.LoungeIdentityGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@DataJpaTest
@Import({TrayStackingService.class, TrayStackingNicknameService.class, LoungeContentValidator.class})
class TrayStackingNicknameServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 21, 12, 0);

    @MockBean
    private SlackClient slackClient;

    @Autowired
    private TrayStackingNicknameService nicknameService;

    @Autowired
    private TrayStackingService trayStackingService;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private TrayStackingPlayerRepository playerRepository;

    @Autowired
    private LoungeFilterRuleRepository filterRuleRepository;

    @BeforeEach
    void setUp() {
        for (String deviceId : List.of("me", "other", "r1", "r2", "r3", "r4", "r5")) {
            deviceRepository.save(Device.builder().id(deviceId).campus(Campus.SINGWAN).registeredAt(NOW).build());
        }
        String roundId = trayStackingService.startRoundAt("me", NOW).roundId();
        trayStackingService.submitRecordAt("me", roundId, Campus.SINGWAN, 5, 0, NOW.plusMinutes(1));
        trayStackingService.startRoundAt("other", NOW);
    }

    @Test
    @DisplayName("닉네임을 바꾸면 순위에 반영되고, 다음 날부터 다시 바꿀 수 있다")
    void changesNicknameOncePerDay() {
        var before = trayStackingService.getLeaderboardAt("me", NOW.toLocalDate()).me();
        assertThat(before.nicknameChanged()).isFalse();
        assertThat(before.canChangeNickname()).isTrue();

        nicknameService.changeAt("me", "  학식   왕 ", NOW);

        var after = trayStackingService.getLeaderboardAt("me", NOW.toLocalDate()).me();
        assertThat(after.nickname()).isEqualTo("학식 왕");
        assertThat(after.nicknameChanged()).isTrue();
        assertThat(after.canChangeNickname()).isFalse();
        nicknameService.changeAt("me", "학식 왕", NOW.plusHours(1));
        assertRejected("me", "식판 장인", NOW.plusHours(1), "하루에 한 번");

        nicknameService.changeAt("me", "식판 장인", NOW.plusDays(1));
        assertThat(nicknameOf("me")).isEqualTo("식판 장인");

        nicknameService.changeAt("me", "tray", NOW.plusDays(2));
        nicknameService.changeAt("me", "Tray", NOW.plusDays(3));
        assertThat(nicknameOf("me")).isEqualTo("Tray");
    }

    @Test
    @DisplayName("길이, 글자, 사칭, 금칙어, 중복을 확인하고 참가하지 않은 기기는 정할 수 없다")
    void rejectsInvalidNicknames() {
        filterRuleRepository.save(new LoungeFilterRule("나쁜말", LoungeFilterRuleType.COMPACT, true));
        nicknameService.changeAt("other", "학식왕", NOW);
        String before = nicknameOf("me");

        assertRejected("me", null, NOW, "2~10자");
        assertRejected("me", "왕", NOW, "2~10자");
        assertRejected("me", "열한글자가넘는닉네임요", NOW, "2~10자");
        assertRejected("me", "학식🍚왕", NOW, "한글, 영문, 숫자");
        assertRejected("me", "ㅋㅋㅋ", NOW, "한글, 영문, 숫자");
        assertRejected("me", "운 영자1", NOW, "운영자로 오해");
        assertRejected("me", "Admin", NOW, "운영자로 오해");
        assertRejected("me", "나쁜 말", NOW, "부적절한");
        assertRejected("me", "학식왕", NOW, "다른 사람이 쓰고 있는");
        assertRejected("r1", "새로운이름", NOW, "게임을 먼저 한 판");
        assertThat(nicknameOf("me")).isEqualTo(before);
    }

    @Test
    @DisplayName("다시 뽑은 닉네임은 10자가 넘어도 쓸 수 있다")
    void acceptsGeneratedNickname() {
        assertThat(LoungeIdentityGenerator.isGeneratedNickname(nicknameService.generateRandom())).isTrue();
        assertThat(LoungeIdentityGenerator.isGeneratedNickname("나쁜 판다 96")).isFalse();

        nicknameService.changeAt("me", "호기심많은 고슴도치 07", NOW);

        assertThat(nicknameOf("me")).isEqualTo("호기심많은 고슴도치 07");
    }

    @Test
    @DisplayName("신고가 5번 쌓이면 자동 닉네임으로 되돌리고, 그날은 다시 바꿀 수 없다")
    void resetsNicknameAfterFiveReports() {
        nicknameService.changeAt("me", "이상한이름", NOW.minusDays(1));

        for (String reporter : List.of("r1", "r2", "r3", "r4")) {
            nicknameService.reportAt(reporter, "이상한이름", NOW);
        }
        assertReportRejected("r1", "이상한이름", "이미 신고한");
        assertThat(nicknameOf("me")).isEqualTo("이상한이름");

        nicknameService.reportAt("r5", "이상한이름", NOW);

        assertThat(LoungeIdentityGenerator.isGeneratedNickname(nicknameOf("me"))).isTrue();
        assertRejected("me", "이상한이름", NOW, "하루에 한 번");
        assertReportRejected("other", "이상한이름", "이미 바뀐");
        verify(slackClient).sendMessageAsync(contains("5회 누적"), eq(SlackChannels.REPORT));

        assertRejected("me", "이상한이름", NOW.plusDays(1), "더 이상 쓸 수 없는");
        nicknameService.changeAt("me", "학식왕", NOW.plusDays(1));
        assertThat(nicknameOf("me")).isEqualTo("학식왕");
    }

    @Test
    @DisplayName("다른 닉네임으로 바꿨다가 돌아와도 전에 받은 신고를 이어서 센다")
    void keepsReportCountWhenReturningToNickname() {
        nicknameService.changeAt("me", "이상한이름", NOW.minusDays(3));
        for (String reporter : List.of("r1", "r2", "r3", "r4")) {
            nicknameService.reportAt(reporter, "이상한이름", NOW.minusDays(3));
        }
        nicknameService.changeAt("me", "학식왕", NOW.minusDays(2));
        nicknameService.changeAt("me", "이상한이름", NOW.minusDays(1));

        nicknameService.reportAt("r5", "이상한이름", NOW);

        assertThat(LoungeIdentityGenerator.isGeneratedNickname(nicknameOf("me"))).isTrue();
    }

    @Test
    @DisplayName("내 닉네임과 자동 닉네임은 신고할 수 없고, 등록되지 않은 기기의 신고는 받지 않는다")
    void rejectsInvalidReports() {
        nicknameService.changeAt("me", "학식왕", NOW);

        assertReportRejected("me", "학식왕", "내 닉네임");
        assertReportRejected("fake", "학식왕", "기기 정보");
        assertReportRejected("me", nicknameOf("other"), "자동으로 정해진");
    }

    private String nicknameOf(String deviceId) {
        return playerRepository.findById(deviceId).map(TrayStackingPlayer::getNickname).orElseThrow();
    }

    private void assertRejected(String deviceId, String nickname, LocalDateTime now, String message) {
        assertThatThrownBy(() -> nicknameService.changeAt(deviceId, nickname, now))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining(message);
    }

    private void assertReportRejected(String reporter, String nickname, String message) {
        assertThatThrownBy(() -> nicknameService.reportAt(reporter, nickname, NOW))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining(message);
    }
}
