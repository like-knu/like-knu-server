package com.woopaca.likeknu;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum DataReportReason {

    WRONG_INFO("이름, 층, 메뉴 등이 달라요", "내용이 틀렸어요"),
    REMOVED("없어졌어요"),
    MISSING("빠진 정보가 있어요", "필요한 내용이 빠졌어요"),
    WRONG_LOCATION("위치가 달라요"),
    WRONG_TIME("운영 시간이 달라요"),
    CLOSED("운영하지 않아요"),
    MISUNDERSTOOD("질문을 잘못 이해했어요"),
    INAPPROPRIATE("부적절한 내용이에요"),
    ETC("기타");

    private final String description;
    /** 챗봇 답변을 평가할 때 앱에 보이는 문구 */
    private final String chatDescription;

    DataReportReason(String description) {
        this(description, description);
    }

    public String describe(DataReportTargetType targetType) {
        return targetType == DataReportTargetType.CHAT_ANSWER ? chatDescription : description;
    }
}
