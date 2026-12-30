package com.woopaca.likeknu;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 제보할 수 있는 정보의 종류. 대상을 골라서 제보하는 종류를 추가하면 DataReportTargetFinder도 함께 구현한다.
 */
@Getter
@RequiredArgsConstructor
public enum DataReportTargetType {

    CAMPUS_PLACE("캠퍼스 맵", "지도에 없는 곳"),
    CAFETERIA("식당메뉴", "목록에 없는 식당"),
    /** 찾는 학과가 없다는 제보만 받는다. */
    DEPARTMENT("학과", "목록에 없는 학과"),
    CHAT_ANSWER("챗봇", "답변을 고르지 않음");

    private final String description;
    /** 대상을 정하지 않은 제보를 Slack에 알릴 때 대상 이름 대신 쓴다. */
    private final String missingDescription;
}
