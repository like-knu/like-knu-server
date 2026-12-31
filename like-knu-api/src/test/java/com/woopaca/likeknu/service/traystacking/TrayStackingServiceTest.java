package com.woopaca.likeknu.service.traystacking;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.CampusScore;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.Ranker;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingRankingResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.TrayStackingRound;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.TrayStackingRecordRepository;
import com.woopaca.likeknu.repository.TrayStackingRoundRepository;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

@DataJpaTest
@Import({AdminLinks.class, TrayStackingService.class, TrayStackingNicknameService.class, LoungeContentValidator.class})
class TrayStackingServiceTest {

    /** 월요일 */
    private static final LocalDateTime MONDAY = LocalDateTime.of(2026, 12, 21, 12, 0);

    @MockitoBean
    private SlackClient slackClient;

    @Autowired
    private TrayStackingService trayStackingService;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private TrayStackingRecordRepository recordRepository;

    @Autowired
    private TrayStackingRoundRepository roundRepository;

    @Test
    @DisplayName("순위는 한 주의 기록 중 가장 높은 것으로 매기고, 월요일에 새로 시작한다")
    void ranksByBestRecordOfWeek() {
        play("me", Campus.SINGWAN, 10, 1, MONDAY);
        play("me", Campus.SINGWAN, 7, 7, MONDAY.plusHours(1));
        play("me", Campus.SINGWAN, 30, 2, MONDAY.plusDays(1));
        play("me", Campus.SINGWAN, 20, 3, MONDAY.plusDays(2));
        play("me", Campus.SINGWAN, 25, 4, LocalDate.of(2026, 12, 27).atTime(23, 59, 30));

        TrayStackingLeaderboardResponse leaderboard = leaderboard("me", MONDAY.plusDays(6));

        assertThat(recordRepository.count()).isOne();
        assertThat(leaderboard.weekStart()).isEqualTo("2026-12-21");
        assertThat(leaderboard.weekEnd()).isEqualTo("2026-12-27");
        assertThat(leaderboard.me().score()).isEqualTo(30);
        assertThat(leaderboard.me().perfects()).isEqualTo(2);

        TrayStackingLeaderboardResponse nextWeek = leaderboard("me", MONDAY.plusDays(7));
        assertThat(nextWeek.me()).isNull();
        assertThat(nextWeek.top()).isEmpty();
        assertThat(nextWeek.comparedPlayers()).isZero();
        assertThat(nextWeek.lastWeek().champions()).extracting(Ranker::score).containsExactly(30);
        assertThat(nextWeek.lastWeek().winnerCampus()).isNull();
    }

    @Test
    @DisplayName("같은 층수면 딱 맞춘 횟수로 앞서고, 그것도 같으면 공동 순위다")
    void ranksByFloorsThenPerfects() {
        play("a", Campus.SINGWAN, 20, 1, MONDAY);
        play("b", Campus.SINGWAN, 20, 5, MONDAY);
        play("c", Campus.CHEONAN, 20, 1, MONDAY);
        play("d", Campus.CHEONAN, 5, 0, MONDAY);

        TrayStackingLeaderboardResponse leaderboard = leaderboard("d", MONDAY);

        assertThat(leaderboard.top()).extracting(Ranker::rank, Ranker::perfects, Ranker::isMine)
                .containsExactly(tuple(1, 5, false), tuple(2, 1, false), tuple(2, 1, false), tuple(4, 0, true));
        assertThat(leaderboard.nearby()).isEmpty();
    }

    @Test
    @DisplayName("캠퍼스는 참가자가 가장 적은 캠퍼스에 맞춘 같은 인원의 평균으로 순위를 매기고, 3명이 안 되는 캠퍼스는 순위에서 뺀다")
    void comparesCampusesWithSameNumberOfPlayers() {
        play("s1", Campus.SINGWAN, 30, 0, MONDAY);
        play("s2", Campus.SINGWAN, 25, 0, MONDAY);
        play("s3", Campus.SINGWAN, 20, 0, MONDAY);
        play("s4", Campus.SINGWAN, 1, 0, MONDAY);
        play("c1", Campus.CHEONAN, 40, 0, MONDAY);
        play("c2", Campus.CHEONAN, 20, 0, MONDAY);
        play("c3", Campus.CHEONAN, 10, 0, MONDAY);
        play("y1", Campus.YESAN, 150, 0, MONDAY);

        TrayStackingLeaderboardResponse leaderboard = leaderboard(null, MONDAY);

        assertThat(leaderboard.comparedPlayers()).isEqualTo(3);
        assertThat(leaderboard.campuses()).containsExactly(
                new CampusScore("singwan", 25.0, 4, 0),
                new CampusScore("cheonan", 23.3, 3, 0),
                new CampusScore("yesan", 0.0, 1, 2)
        );
        assertThat(leaderboard(null, MONDAY.plusWeeks(1)).lastWeek().winnerCampus()).isEqualTo("singwan");
    }

    @Test
    @DisplayName("3명 이상 참가한 캠퍼스가 둘보다 적으면 우승 캠퍼스가 없다")
    void hasNoWinnerWithoutOpponent() {
        play("s1", Campus.SINGWAN, 30, 0, MONDAY);
        play("s2", Campus.SINGWAN, 25, 0, MONDAY);
        play("c1", Campus.CHEONAN, 40, 0, MONDAY);

        TrayStackingLeaderboardResponse beforeStart = leaderboard(null, MONDAY);
        assertThat(beforeStart.comparedPlayers()).isZero();
        assertThat(beforeStart.campuses()).containsExactly(
                new CampusScore("singwan", 0.0, 2, 1),
                new CampusScore("cheonan", 0.0, 1, 2),
                new CampusScore("yesan", 0.0, 0, 3)
        );

        play("s3", Campus.SINGWAN, 5, 0, MONDAY);
        assertThat(leaderboard(null, MONDAY).campuses().get(0)).isEqualTo(new CampusScore("singwan", 20.0, 3, 0));
        assertThat(leaderboard(null, MONDAY.plusWeeks(1)).lastWeek().winnerCampus()).isNull();
    }

    @Test
    @DisplayName("캠퍼스 점수는 많아도 상위 10명까지만 센다")
    void comparesUpToTenPlayers() {
        for (int i = 0; i < 12; i++) {
            play("s" + i, Campus.SINGWAN, i < 10 ? 20 : 1, 0, MONDAY);
            play("y" + i, Campus.YESAN, 10, 0, MONDAY);
        }

        TrayStackingLeaderboardResponse leaderboard = leaderboard(null, MONDAY);

        assertThat(leaderboard.comparedPlayers()).isEqualTo(10);
        assertThat(leaderboard.campuses().get(0).score()).isEqualTo(20.0);
    }

    @Test
    @DisplayName("한 주 동안은 처음 기록한 캠퍼스로 남고, 다음 주에는 새 캠퍼스로 참가한다")
    void keepsCampusDuringWeek() {
        play("me", Campus.YESAN, 10, 0, MONDAY);
        play("me", Campus.CHEONAN, 20, 0, MONDAY.plusDays(1));
        play("me", Campus.CHEONAN, 20, 0, MONDAY.plusDays(7));

        assertThat(leaderboard("me", MONDAY.plusDays(1)).me().campus()).isEqualTo("yesan");
        assertThat(leaderboard("me", MONDAY.plusDays(7)).me().campus()).isEqualTo("cheonan");
    }

    @Test
    @DisplayName("20위 밖이면 상위권과 겹치지 않게 내 앞뒤 순위를 함께 보여주고, 닉네임은 바뀌지 않는다")
    void showsNearbyRanks() {
        for (int i = 0; i < 30; i++) {
            play("p" + i, Campus.SINGWAN, 100 - i, 0, MONDAY);
        }

        assertThat(leaderboard("p25", MONDAY).top()).hasSize(20);
        assertThat(leaderboard("p25", MONDAY).nearby()).extracting(Ranker::rank).containsExactly(24, 25, 26, 27, 28);
        assertThat(leaderboard("p20", MONDAY).nearby()).extracting(Ranker::rank).containsExactly(21, 22, 23);
        assertThat(leaderboard("p29", MONDAY).nearby()).extracting(Ranker::rank).containsExactly(28, 29, 30);
        assertThat(leaderboard("p19", MONDAY).nearby()).isEmpty();
        assertThat(leaderboard(null, MONDAY).playerCount()).isEqualTo(30);

        String nickname = leaderboard("p25", MONDAY).me().nickname();
        play("p25", Campus.SINGWAN, 1, 0, MONDAY.plusDays(7));
        assertThat(leaderboard("p25", MONDAY.plusDays(7)).me().nickname()).isEqualTo(nickname);
    }

    @Test
    @DisplayName("전체 순위를 50명씩 나눠 주고, 어느 페이지에서나 내 순위와 위치를 알려준다")
    void showsWholeRankingByPage() {
        for (int i = 0; i < 60; i++) {
            play("p" + i, Campus.SINGWAN, i < 2 ? 100 : 100 - i, 0, MONDAY);
        }
        play("old", Campus.SINGWAN, 150, 0, MONDAY.minusWeeks(1));

        TrayStackingRankingResponse first = ranking("p54", 1);
        assertThat(first.playerCount()).isEqualTo(60);
        assertThat(first.rankers()).hasSize(50);
        assertThat(first.rankers()).extracting(Ranker::rank).startsWith(1, 1, 3).endsWith(50);
        assertThat(first.rankers()).noneMatch(Ranker::isMine);
        assertThat(first.hasNext()).isTrue();
        assertThat(first.me().rank()).isEqualTo(55);
        assertThat(first.myIndex()).isEqualTo(54);

        TrayStackingRankingResponse second = ranking("p54", 2);
        assertThat(second.rankers()).extracting(Ranker::rank)
                .containsExactly(51, 52, 53, 54, 55, 56, 57, 58, 59, 60);
        assertThat(second.rankers().get(4).isMine()).isTrue();
        assertThat(second.hasNext()).isFalse();

        assertThat(ranking("p54", 3).rankers()).isEmpty();
        assertThat(ranking("p54", 3).hasNext()).isFalse();
        assertThat(ranking("p54", 0).rankers()).isEqualTo(first.rankers());
        assertThat(ranking("old", 1).me()).isNull();
        assertThat(ranking(null, 1).myIndex()).isNull();
    }

    @Test
    @DisplayName("걸린 시간에 비해 층수가 지나치거나 시작하지 않은 판의 기록, 등록되지 않은 기기는 받지 않는다")
    void rejectsImpossibleRecords() {
        register("me");
        String oldRound = trayStackingService.startRoundAt("me", MONDAY).roundId();
        String round = trayStackingService.startRoundAt("me", MONDAY).roundId();
        LocalDateTime later = MONDAY.plusSeconds(3);

        assertRejected("me", round, Campus.SINGWAN, 21, 0, later);
        assertRejected("me", round, Campus.SINGWAN, 0, 0, later);
        assertRejected("me", round, Campus.SINGWAN, 5, 6, later);
        assertRejected("me", round, Campus.SINGWAN, 201, 0, MONDAY.plusHours(1));
        assertRejected("me", oldRound, Campus.SINGWAN, 5, 0, later);
        assertRejected("me", null, Campus.SINGWAN, 5, 0, later);
        assertRejected("me", round, Campus.ALL, 5, 0, later);
        assertRejected("fake", round, Campus.SINGWAN, 5, 0, later);
        assertThatThrownBy(() -> trayStackingService.startRoundAt("fake", MONDAY)).isInstanceOf(BusinessException.class);
        assertThat(recordRepository.count()).isZero();

        trayStackingService.submitRecordAt("me", round, Campus.SINGWAN, 20, 0, later);
        trayStackingService.submitRecordAt("me", round, Campus.SINGWAN, 20, 0, later.plusSeconds(1));
        assertThat(recordRepository.count()).isOne();
    }

    @Test
    @DisplayName("최고 기록이 아닌 판도 모두 남기고, 기록을 받지 못한 판은 층수를 비워 둔다")
    void keepsEveryRound() {
        play("me", Campus.SINGWAN, 30, 2, MONDAY);
        play("me", Campus.SINGWAN, 10, 1, MONDAY.plusMinutes(2));
        String roundId = trayStackingService.startRoundAt("me", MONDAY.plusMinutes(5)).roundId();

        assertThat(roundRepository.findAll())
                .extracting(TrayStackingRound::getDeviceId, TrayStackingRound::getStartedAt,
                        TrayStackingRound::getFinishedAt, TrayStackingRound::getFloors, TrayStackingRound::getPerfects)
                .containsExactlyInAnyOrder(
                        tuple("me", MONDAY.minusMinutes(1), MONDAY, 30, 2),
                        tuple("me", MONDAY.plusMinutes(1), MONDAY.plusMinutes(2), 10, 1),
                        tuple("me", MONDAY.plusMinutes(5), null, null, null)
                );

        LocalDateTime finishedAt = MONDAY.plusMinutes(6);
        assertRejected("me", roundId, Campus.SINGWAN, 201, 0, finishedAt);
        assertThat(roundRepository.findByRoundId(roundId).orElseThrow().getFinishedAt()).isNull();

        trayStackingService.submitRecordAt("me", roundId, Campus.SINGWAN, 5, 0, finishedAt);
        trayStackingService.submitRecordAt("me", roundId, Campus.SINGWAN, 5, 0, finishedAt.plusSeconds(3));
        assertThat(roundRepository.findByRoundId(roundId).orElseThrow().getFinishedAt()).isEqualTo(finishedAt);
    }

    @Test
    @DisplayName("한 기기가 하루에 남길 수 있는 판 수를 넘기면 판은 남기지 않고 순위에만 반영한다")
    void limitsDailyRounds() {
        register("me");
        LocalDateTime today = MONDAY.toLocalDate().atStartOfDay();
        roundRepository.saveAll(IntStream.range(0, TrayStackingService.MAX_DAILY_ROUNDS)
                .mapToObj(i -> new TrayStackingRound("round" + i, "me", today))
                .toList());

        play("me", Campus.SINGWAN, 30, 2, MONDAY);
        assertThat(roundRepository.count()).isEqualTo(TrayStackingService.MAX_DAILY_ROUNDS);
        assertThat(leaderboard("me", MONDAY).me().score()).isEqualTo(30);

        play("other", Campus.SINGWAN, 10, 0, MONDAY);
        play("me", Campus.SINGWAN, 10, 0, MONDAY.plusDays(1));
        assertThat(roundRepository.count()).isEqualTo(TrayStackingService.MAX_DAILY_ROUNDS + 2);
    }

    private void assertRejected(String deviceId, String roundId, Campus campus, int floors, int perfects, LocalDateTime now) {
        assertThatThrownBy(() -> trayStackingService.submitRecordAt(deviceId, roundId, campus, floors, perfects, now))
                .isInstanceOf(BusinessException.class);
    }

    private TrayStackingLeaderboardResponse leaderboard(String deviceId, LocalDateTime now) {
        return trayStackingService.getLeaderboardAt(deviceId, now.toLocalDate());
    }

    private TrayStackingRankingResponse ranking(String deviceId, int page) {
        return trayStackingService.getRankingAt(deviceId, page, MONDAY.toLocalDate());
    }

    private void play(String deviceId, Campus campus, int floors, int perfects, LocalDateTime finishedAt) {
        register(deviceId);
        String roundId = trayStackingService.startRoundAt(deviceId, finishedAt.minusMinutes(1)).roundId();
        trayStackingService.submitRecordAt(deviceId, roundId, campus, floors, perfects, finishedAt);
    }

    private void register(String deviceId) {
        if (!deviceRepository.existsById(deviceId)) {
            deviceRepository.save(Device.builder()
                    .id(deviceId)
                    .campus(Campus.SINGWAN)
                    .registeredAt(MONDAY)
                    .build());
        }
    }
}
