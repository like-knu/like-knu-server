package com.woopaca.likeknu.collector.announcement.content;

/**
 * 공지에 붙은 파일
 *
 * @param link 내려받는 주소. 공지 화면에 적힌 그대로라 상대 주소일 수 있다.
 */
public record AnnouncementAttachment(String name, String link) {
}
