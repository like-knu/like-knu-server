package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;

import java.time.LocalDate;

/**
 * 답변에 사용한 앱 화면. AI가 아니라 실제로 조회한 결과로 만든다. 화면을 여는 데 필요 없는 값은 null이다.
 *
 * @param campus 화면을 열 캠퍼스
 * @param id 공지 ID
 * @param url 공지 원문이나 학과 홈페이지 주소
 * @param date 공지 날짜
 */
public record ChatSource(Type type, String title, Campus campus, String id, String url, LocalDate date) {

    static ChatSource of(Type type, String title, Campus campus) {
        return new ChatSource(type, title, campus, null, null, null);
    }

    static ChatSource announcement(Announcement announcement) {
        return new ChatSource(Type.ANNOUNCEMENT, announcement.getAnnouncementTitle(), null,
                announcement.getId(), announcement.getAnnouncementUrl(), announcement.getAnnouncementDate());
    }

    static ChatSource departmentHomepage(Department department) {
        return new ChatSource(Type.DEPARTMENT_HOMEPAGE, department.getName() + " 홈페이지", null,
                null, department.getHomepageUrl(), null);
    }

    /** DEPARTMENT_SELECT는 학과를 고르는 화면이다. */
    public enum Type {
        MEAL, SHUTTLE, SCHEDULE, ANNOUNCEMENT, DEPARTMENT_HOMEPAGE, DEPARTMENT_SELECT
    }
}
