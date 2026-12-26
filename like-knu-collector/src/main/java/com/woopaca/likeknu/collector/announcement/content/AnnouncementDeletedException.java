package com.woopaca.likeknu.collector.announcement.content;

/** 학교가 글이 없다고 답한 공지. 연결 오류나 바뀐 화면처럼 이유를 모르는 경우와 구분한다. */
public class AnnouncementDeletedException extends RuntimeException {

    public AnnouncementDeletedException() {
        super("원문에서 삭제된 공지다.");
    }
}
