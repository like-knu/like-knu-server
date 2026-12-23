package com.woopaca.likeknu;

public enum LoungeFilterRuleType {

    /** 원문(공백 유지)에서 찾아 차단한다. */
    TEXT,

    /** 공백을 모두 제거한 문자열에서 찾아 차단한다. 단어 경계를 넘어 붙으면 오탐될 수 있다. */
    COMPACT,

    /** 금칙어를 포함하지만 정상적인 표현. 금칙어 검사 전에 제거한다. */
    ALLOW,

    /** 원문에서 찾아 차단하는 홍보성 링크. */
    LINK
}
