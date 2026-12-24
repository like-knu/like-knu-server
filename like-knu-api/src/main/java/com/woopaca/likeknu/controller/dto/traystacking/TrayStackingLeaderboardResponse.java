package com.woopaca.likeknu.controller.dto.traystacking;

import java.time.LocalDate;
import java.util.List;

/**
 * @param comparedPlayers 캠퍼스마다 상위 몇 명의 평균으로 순위를 매기는지. 순위에 오른 캠퍼스가 없으면 0
 * @param campuses        점수가 높은 순서. 참가자가 모자라 순위에 오르지 못한 캠퍼스도 뒤에 포함한다.
 * @param top             상위권
 * @param nearby          내가 상위권 밖일 때 내 앞뒤 순위. 상위권이거나 기록이 없으면 빈 목록
 * @param me              이번 주 기록이 없으면 null
 * @param lastWeek        지난주 기록이 없으면 null
 */
public record TrayStackingLeaderboardResponse(
        LocalDate weekStart,
        LocalDate weekEnd,
        int playerCount,
        int comparedPlayers,
        List<CampusScore> campuses,
        List<Ranker> top,
        List<Ranker> nearby,
        MyRank me,
        LastWeek lastWeek
) {

    /**
     * @param neededPlayers 순위에 오르려면 더 필요한 참가자 수. 이미 올라 있으면 0
     */
    public record CampusScore(String campus, double score, int playerCount, int neededPlayers) {
    }

    public record Ranker(int rank, String nickname, String campus, int score, int perfects, boolean isMine) {
    }

    /**
     * @param nicknameChanged   자동으로 정해진 닉네임을 바꾼 적이 있는지 여부
     * @param canChangeNickname 오늘 닉네임을 바꿀 수 있는지 여부
     */
    public record MyRank(
            int rank,
            String nickname,
            boolean nicknameChanged,
            boolean canChangeNickname,
            String campus,
            int score,
            int perfects
    ) {
    }

    /**
     * @param winnerCampus 순위에 오른 캠퍼스가 둘보다 적거나 점수가 같으면 null
     */
    public record LastWeek(String winnerCampus, List<Ranker> champions) {
    }
}
