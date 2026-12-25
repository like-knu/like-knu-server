package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;

/**
 * 답변에 사용한 앱 화면. AI가 아니라 실제로 조회한 결과로 만든다.
 *
 * @param campus 화면을 열 캠퍼스. 캠퍼스와 무관하면 null
 */
public record ChatSource(Type type, String title, Campus campus) {

    public enum Type {
        MEAL, SHUTTLE, SCHEDULE
    }
}
