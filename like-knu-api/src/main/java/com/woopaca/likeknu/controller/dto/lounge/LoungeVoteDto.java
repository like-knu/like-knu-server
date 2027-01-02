package com.woopaca.likeknu.controller.dto.lounge;

import com.woopaca.likeknu.LoungeVoteChoice;

import java.util.List;

/**
 * @param myChoice 아직 투표하지 않았으면 null
 * @param result   아직 투표하지 않았으면 null
 */
public record LoungeVoteDto(
        String optionA,
        String optionB,
        long totalCount,
        LoungeVoteChoice myChoice,
        Result result
) {

    public record Result(long countA, long countB, List<CampusResult> campuses) {
    }

    /** 참여자가 적은 캠퍼스는 한두 명의 선택이 드러나지 않도록 countA와 countB를 null로 보낸다. */
    public record CampusResult(String campus, Long countA, Long countB) {
    }
}
