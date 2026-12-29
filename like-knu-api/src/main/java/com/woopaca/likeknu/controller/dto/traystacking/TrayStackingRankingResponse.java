package com.woopaca.likeknu.controller.dto.traystacking;

import com.woopaca.likeknu.controller.dto.traystacking.TrayStackingLeaderboardResponse.Ranker;

import java.util.List;

/**
 * 이번 주 전체 순위의 한 페이지
 *
 * @param me      이번 주 기록이 없으면 null
 * @param myIndex 전체 순위에서 내가 몇 번째인지(0부터). 공동 순위가 있으면 순위와 다르다. 이번 주 기록이 없으면 null
 */
public record TrayStackingRankingResponse(
        int playerCount,
        List<Ranker> rankers,
        boolean hasNext,
        Ranker me,
        Integer myIndex
) {
}
