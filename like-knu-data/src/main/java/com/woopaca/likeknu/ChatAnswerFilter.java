package com.woopaca.likeknu;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 어드민에서 확인할 챗봇 답변을 고르는 기준 */
@Getter
@RequiredArgsConstructor
public enum ChatAnswerFilter {

    ALL("전체"),
    /** 틀리면 학생이 손해를 볼 수 있어 먼저 확인할 답변 */
    DATE_OR_AMOUNT("날짜·금액"),
    BAD("아쉬워요"),
    FAILED("답변 실패"),
    NO_SOURCE("출처 없음");

    private final String description;
}
