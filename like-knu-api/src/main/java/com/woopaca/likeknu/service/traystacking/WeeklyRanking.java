package com.woopaca.likeknu.service.traystacking;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.TrayStackingRecord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 한 주의 기록으로 매긴 순위.
 * - 개인 점수: 그 주에 가장 높이 쌓은 층수. 같으면 그 판에서 딱 맞춘 횟수가 많은 쪽이 앞서고, 그것도 같으면 공동 순위다.
 * - 캠퍼스 점수: 상위권 점수의 평균. 참가자가 적은 캠퍼스에 맞춰 같은 인원으로 계산한다.
 *   한두 명의 점수로 순위가 정해지지 않도록 참가자가 3명 이상인 캠퍼스만 순위에 올린다.
 *
 * @param entries 순위가 높은 순서
 */
record WeeklyRanking(List<Entry> entries, int comparedPlayers, List<CampusScore> campuses) {

    private static final int MIN_COMPARED_PLAYERS = 3;
    private static final int MAX_COMPARED_PLAYERS = 10;

    /**
     * @param score 순위에 오르지 못한 캠퍼스는 0
     */
    record CampusScore(Campus campus, double score, int playerCount) {

        /** 순위에 오르려면 더 필요한 참가자 수. 이미 올라 있으면 0 */
        int neededPlayers() {
            return Math.max(0, MIN_COMPARED_PLAYERS - playerCount);
        }

        private boolean isCompeting() {
            return neededPlayers() == 0;
        }
    }

    record Entry(int rank, String deviceId, Campus campus, int score, int perfects) {

        private boolean isTiedWith(Entry other) {
            return score == other.score && perfects == other.perfects;
        }

        private Entry withRank(int rank) {
            return new Entry(rank, deviceId, campus, score, perfects);
        }
    }

    static WeeklyRanking of(List<TrayStackingRecord> records) {
        List<Entry> sorted = records.stream()
                .map(WeeklyRanking::toEntry)
                .sorted(Comparator.comparingInt(Entry::score).reversed()
                        .thenComparing(Comparator.comparingInt(Entry::perfects).reversed())
                        .thenComparing(Entry::deviceId))
                .toList();

        List<Entry> entries = new ArrayList<>();
        for (int index = 0; index < sorted.size(); index++) {
            Entry entry = sorted.get(index);
            boolean isTied = index > 0 && entry.isTiedWith(sorted.get(index - 1));
            entries.add(entry.withRank(isTied ? entries.get(index - 1).rank() : index + 1));
        }

        Map<Campus, List<Entry>> entriesByCampus = entries.stream().collect(Collectors.groupingBy(Entry::campus));
        int smallestCampus = entriesByCampus.values().stream()
                .mapToInt(List::size)
                .filter(playerCount -> playerCount >= MIN_COMPARED_PLAYERS)
                .min()
                .orElse(0);
        int comparedPlayers = Math.min(smallestCampus, MAX_COMPARED_PLAYERS);
        List<CampusScore> campuses = Arrays.stream(Campus.values())
                .filter(campus -> campus != Campus.ALL)
                .map(campus -> toCampusScore(campus, entriesByCampus.getOrDefault(campus, List.of()), comparedPlayers))
                .sorted(Comparator.comparingDouble(CampusScore::score)
                        .thenComparingInt(CampusScore::playerCount)
                        .reversed())
                .toList();
        return new WeeklyRanking(List.copyOf(entries), comparedPlayers, campuses);
    }

    Optional<Entry> find(String deviceId) {
        return entries.stream().filter(entry -> entry.deviceId().equals(deviceId)).findAny();
    }

    /** 상위 topLimit명 밖에 있을 때만 앞뒤 순위를 찾는다. 이미 상위권에 보이는 사람은 뺀다. */
    List<Entry> findNearby(String deviceId, int topLimit, int range) {
        return IntStream.range(topLimit, entries.size())
                .filter(index -> entries.get(index).deviceId().equals(deviceId))
                .mapToObj(index -> entries.subList(
                        Math.max(topLimit, index - range), Math.min(entries.size(), index + range + 1)))
                .findAny()
                .orElse(List.of());
    }

    Optional<Campus> findWinnerCampus() {
        List<CampusScore> competing = campuses.stream().filter(CampusScore::isCompeting).toList();
        if (competing.size() < 2 || competing.get(0).score() == competing.get(1).score()) {
            return Optional.empty();
        }
        return Optional.of(competing.get(0).campus());
    }

    private static Entry toEntry(TrayStackingRecord record) {
        return new Entry(0, record.getDeviceId(), record.getCampus(), record.getFloors(), record.getPerfects());
    }

    private static CampusScore toCampusScore(Campus campus, List<Entry> entries, int comparedPlayers) {
        double average = entries.stream()
                .limit(entries.size() < MIN_COMPARED_PLAYERS ? 0 : comparedPlayers)
                .mapToInt(Entry::score)
                .average()
                .orElse(0);
        return new CampusScore(campus, Math.round(average * 10) / 10.0, entries.size());
    }
}
