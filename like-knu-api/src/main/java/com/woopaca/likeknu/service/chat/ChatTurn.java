package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.Announcement;

import java.time.LocalDate;
import java.util.List;

/**
 * 질문 하나를 처리하는 데 필요한 정보
 *
 * @param messageId 답변 메시지 ID
 * @param departmentId 학생이 고른 학과. 고르지 않았으면 null
 * @param announcement 학생이 보면서 묻는 공지. 없으면 null
 * @param history 이전 질문과 답변. 오래된 순
 */
public record ChatTurn(String conversationId, Long messageId, Campus campus, Long departmentId,
                       String question, AskedAnnouncement announcement, List<Exchange> history) {

    /** @param announcement 학생이 그 질문을 할 때 보고 있던 공지. 없으면 null */
    public record Exchange(String question, AskedAnnouncement announcement, String answer) {
    }

    public record AskedAnnouncement(String id, String title, LocalDate date) {

        static AskedAnnouncement of(Announcement announcement) {
            return new AskedAnnouncement(announcement.getId(), announcement.getAnnouncementTitle(),
                    announcement.getAnnouncementDate());
        }

        static AskedAnnouncement of(ChatSource source) {
            return new AskedAnnouncement(source.id(), source.title(), source.date());
        }
    }
}
