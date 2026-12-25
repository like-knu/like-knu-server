package com.woopaca.likeknu;

public enum ChatMessageStatus {

    /** 답변을 만드는 중 */
    IN_PROGRESS,
    COMPLETED,
    /** 학생이 중지함. 그때까지 만든 내용은 남긴다. */
    STOPPED,
    FAILED
}
