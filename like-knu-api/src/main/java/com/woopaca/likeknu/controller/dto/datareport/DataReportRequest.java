package com.woopaca.likeknu.controller.dto.datareport;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.DataReportReason;
import com.woopaca.likeknu.DataReportTargetType;

/**
 * @param targetId 찾는 대상이 없어서 보내는 제보면 null
 * @param targetDetail 제보할 때 보고 있던 내용. 식당메뉴면 날짜
 * @param content 대상이 있고 유형이 기타가 아니면 비워도 된다.
 */
public record DataReportRequest(
        DataReportTargetType targetType,
        String targetId,
        String targetDetail,
        Campus campus,
        DataReportReason reason,
        String content
) {
}
