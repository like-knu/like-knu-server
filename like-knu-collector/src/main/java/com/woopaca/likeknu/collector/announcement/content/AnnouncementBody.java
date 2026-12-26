package com.woopaca.likeknu.collector.announcement.content;

import java.util.List;

/**
 * 공지 원문에서 읽은 내용
 *
 * @param text 본문 글자. 이미지나 첨부파일만 있으면 빈 문자열
 * @param hasImage 글자로 읽을 수 없는 이미지가 있는지 여부
 * @param attachments 첨부파일 이름
 */
public record AnnouncementBody(String text, boolean hasImage, List<String> attachments) {
}
