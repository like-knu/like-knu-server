package com.woopaca.likeknu;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum DataReportReason {

    WRONG_INFO("이름, 층, 메뉴 등이 달라요"),
    REMOVED("없어졌어요"),
    MISSING("빠진 정보가 있어요"),
    WRONG_LOCATION("위치가 달라요"),
    WRONG_TIME("운영 시간이 달라요"),
    CLOSED("운영하지 않아요"),
    INAPPROPRIATE("부적절한 내용이에요"),
    ETC("기타");

    private final String description;
}
