package com.woopaca.likeknu.service.traystacking;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.CampusScore;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.LastWeek;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.MyRank;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.Ranker;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingRankingResponse;
import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingRoundResponse;
import com.woopaca.likeknu.entity.TrayStackingPlayer;
import com.woopaca.likeknu.entity.TrayStackingRecord;
import com.woopaca.likeknu.entity.TrayStackingRound;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.TrayStackingPlayerRepository;
import com.woopaca.likeknu.repository.TrayStackingRecordRepository;
import com.woopaca.likeknu.repository.TrayStackingRoundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class TrayStackingService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 다음 식판을 보고 누르는 데 아무리 빨라도 한 층에 이만큼은 걸린다. 조작한 기록을 거른다. */
    private static final Duration MIN_TIME_PER_FLOOR = Duration.ofMillis(150);
    /** 사람이 쌓기 어려운 층수 */
    private static final int MAX_FLOORS = 200;
    /** 한 기기가 하루에 남길 수 있는 판 수. 시작 요청을 계속 보내 DB를 채우지 못하게 한다. */
    static final int MAX_DAILY_ROUNDS = 1000;
    private static final int TOP_LIMIT = 20;
    private static final int NEARBY_RANGE = 2;
    private static final int RANKING_PAGE_SIZE = 50;

    private final DeviceRepository deviceRepository;
    private final TrayStackingPlayerRepository playerRepository;
    private final TrayStackingRecordRepository recordRepository;
    private final TrayStackingRoundRepository roundRepository;
    private final TrayStackingNicknameService nicknameService;

    @Transactional
    public TrayStackingRoundResponse startRound(String deviceId) {
        return startRoundAt(deviceId, LocalDateTime.now(SEOUL));
    }

    TrayStackingRoundResponse startRoundAt(String deviceId, LocalDateTime now) {
        lockRegisteredDevice(deviceId);
        String roundId = UUID.randomUUID().toString();
        TrayStackingPlayer player = playerRepository.findById(deviceId)
                .orElseGet(() -> new TrayStackingPlayer(deviceId, nicknameService.generate(deviceId)));
        player.startRound(roundId, now);
        playerRepository.save(player);
        // 넘겨도 게임과 순위는 그대로 두고, 분석용 기록만 남기지 않는다.
        if (roundRepository.countByDeviceIdAndStartedAtGreaterThanEqual(deviceId, now.toLocalDate().atStartOfDay())
                < MAX_DAILY_ROUNDS) {
            roundRepository.save(new TrayStackingRound(roundId, deviceId, now));
        }
        return new TrayStackingRoundResponse(roundId);
    }

    /** 응답을 받지 못한 앱이 같은 기록을 다시 보내도 결과가 같다. */
    @Transactional
    public void submitRecord(String deviceId, String roundId, Campus campus, int floors, int perfects) {
        submitRecordAt(deviceId, roundId, campus, floors, perfects, LocalDateTime.now(SEOUL));
    }

    void submitRecordAt(String deviceId, String roundId, Campus campus, int floors, int perfects, LocalDateTime now) {
        if (campus == null || campus == Campus.ALL) {
            throw new BusinessException("캠퍼스를 선택해 주세요.");
        }
        lockRegisteredDevice(deviceId);
        LocalDateTime startedAt = playerRepository.findById(deviceId)
                .filter(player -> player.getRoundId().equals(roundId))
                .map(TrayStackingPlayer::getRoundStartedAt)
                .orElseThrow(TrayStackingService::invalidRecord);
        validateRecord(floors, perfects, Duration.between(startedAt, now));
        roundRepository.findByRoundId(roundId).ifPresent(round -> round.finish(floors, perfects, now));

        LocalDate weekStart = getWeekStart(now.toLocalDate());
        recordRepository.findByDeviceIdAndWeekStart(deviceId, weekStart).ifPresentOrElse(
                record -> record.updateIfBetter(floors, perfects, now),
                () -> recordRepository.save(TrayStackingRecord.builder()
                        .deviceId(deviceId)
                        .weekStart(weekStart)
                        .campus(campus)
                        .floors(floors)
                        .perfects(perfects)
                        .updatedAt(now)
                        .build())
        );
    }

    public TrayStackingLeaderboardResponse getLeaderboard(String viewerDeviceId) {
        return getLeaderboardAt(viewerDeviceId, LocalDate.now(SEOUL));
    }

    TrayStackingLeaderboardResponse getLeaderboardAt(String viewerDeviceId, LocalDate today) {
        LocalDate weekStart = getWeekStart(today);
        WeeklyRanking ranking = WeeklyRanking.of(recordRepository.findAllByWeekStart(weekStart));
        WeeklyRanking lastRanking = WeeklyRanking.of(recordRepository.findAllByWeekStart(weekStart.minusWeeks(1)));

        List<WeeklyRanking.Entry> top = ranking.entries().stream().limit(TOP_LIMIT).toList();
        List<WeeklyRanking.Entry> nearby = ranking.findNearby(viewerDeviceId, TOP_LIMIT, NEARBY_RANGE);
        List<WeeklyRanking.Entry> champions = lastRanking.entries().stream()
                .filter(entry -> entry.rank() == 1)
                .toList();
        Optional<WeeklyRanking.Entry> mine = ranking.find(viewerDeviceId);

        Map<String, TrayStackingPlayer> players = findPlayers(
                Stream.of(top, nearby, champions, mine.stream().toList()).flatMap(List::stream));
        Function<WeeklyRanking.Entry, Ranker> toRanker = entry -> toRanker(entry, players, viewerDeviceId);

        return new TrayStackingLeaderboardResponse(
                weekStart,
                weekStart.plusDays(6),
                ranking.entries().size(),
                ranking.comparedPlayers(),
                ranking.campuses().stream()
                        .map(campus -> new CampusScore(
                                toResponse(campus.campus()), campus.score(), campus.playerCount(), campus.neededPlayers()))
                        .toList(),
                top.stream().map(toRanker).toList(),
                nearby.stream().map(toRanker).toList(),
                mine.map(entry -> toMyRank(entry, players.get(entry.deviceId()), today)).orElse(null),
                champions.isEmpty()
                        ? null
                        : new LastWeek(lastRanking.findWinnerCampus().map(TrayStackingService::toResponse).orElse(null), champions.stream().map(toRanker).toList())
        );
    }

    /**
     * @param page 1부터 시작한다.
     */
    public TrayStackingRankingResponse getRanking(String viewerDeviceId, int page) {
        return getRankingAt(viewerDeviceId, page, LocalDate.now(SEOUL));
    }

    TrayStackingRankingResponse getRankingAt(String viewerDeviceId, int page, LocalDate today) {
        WeeklyRanking ranking = WeeklyRanking.of(recordRepository.findAllByWeekStart(getWeekStart(today)));
        List<WeeklyRanking.Entry> entries = ranking.entries();
        long offset = (Math.max(page, 1) - 1L) * RANKING_PAGE_SIZE;
        List<WeeklyRanking.Entry> pageEntries = entries.stream().skip(offset).limit(RANKING_PAGE_SIZE).toList();
        Optional<WeeklyRanking.Entry> mine = ranking.find(viewerDeviceId);

        Map<String, TrayStackingPlayer> players = findPlayers(Stream.concat(pageEntries.stream(), mine.stream()));
        return new TrayStackingRankingResponse(
                entries.size(),
                pageEntries.stream().map(entry -> toRanker(entry, players, viewerDeviceId)).toList(),
                offset + pageEntries.size() < entries.size() && !pageEntries.isEmpty(),
                mine.map(entry -> toRanker(entry, players, viewerDeviceId)).orElse(null),
                mine.map(entries::indexOf).orElse(null)
        );
    }

    private Map<String, TrayStackingPlayer> findPlayers(Stream<WeeklyRanking.Entry> entries) {
        List<String> deviceIds = entries.map(WeeklyRanking.Entry::deviceId).distinct().toList();
        return playerRepository.findAllById(deviceIds).stream()
                .collect(Collectors.toMap(TrayStackingPlayer::getDeviceId, Function.identity()));
    }

    private static Ranker toRanker(
            WeeklyRanking.Entry entry, Map<String, TrayStackingPlayer> players, String viewerDeviceId
    ) {
        return new Ranker(
                entry.rank(), players.get(entry.deviceId()).getNickname(), toResponse(entry.campus()),
                entry.score(), entry.perfects(), entry.deviceId().equals(viewerDeviceId));
    }

    private static MyRank toMyRank(WeeklyRanking.Entry entry, TrayStackingPlayer player, LocalDate today) {
        return new MyRank(
                entry.rank(),
                player.getNickname(),
                player.getNicknameChangedAt() != null,
                player.canChangeNicknameOn(today),
                toResponse(entry.campus()),
                entry.score(),
                entry.perfects()
        );
    }

    private static String toResponse(Campus campus) {
        return campus.name().toLowerCase(Locale.ROOT);
    }

    private static LocalDate getWeekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static void validateRecord(int floors, int perfects, Duration elapsed) {
        boolean isPossible = floors >= 1 && floors <= MAX_FLOORS
                && perfects >= 0 && perfects <= floors
                && elapsed.compareTo(MIN_TIME_PER_FLOOR.multipliedBy(floors)) >= 0;
        if (!isPossible) {
            throw invalidRecord();
        }
    }

    private static BusinessException invalidRecord() {
        return new BusinessException("기록을 확인할 수 없어 순위에 반영하지 못했어요.");
    }

    /** 앱이 등록한 기기인지 확인하고, 같은 기기의 요청이 겹쳐도 차례로 처리한다. */
    private void lockRegisteredDevice(String deviceId) {
        if (!StringUtils.hasText(deviceId) || deviceRepository.findByIdForUpdate(deviceId).isEmpty()) {
            throw new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
        }
    }
}
