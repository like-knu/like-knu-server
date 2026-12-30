package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.MealType;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.controller.dto.website.WebsiteResponse;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * chat-eval/data.json에 고정한 공지, 학사일정, 식단, 장소, 동아리. 2026-12-30에 앱에 있던 실제 정보이며 연락처는 가렸다.
 *
 * @param now 평가할 때의 현재 시각
 */
record ChatEvalData(OffsetDateTime now, List<DepartmentData> departments, List<Notice> announcements,
                    List<Schedule> schedules, List<CafeteriaData> cafeterias, List<ClubData> clubs,
                    List<WebsiteResponse> websites, List<CampusPlaceResponse> places) {

    static ChatEvalData load() throws IOException {
        try (InputStream input = new ClassPathResource("chat-eval/data.json").getInputStream()) {
            return JsonMapper.builder().build().readValue(input, ChatEvalData.class);
        }
    }

    record DepartmentData(String name, String college) {
    }

    /**
     * @param department 학과 공지면 학과 이름
     * @param attachment 첨부파일의 글자. 읽지 못하면 null
     */
    record Notice(String title, LocalDate date, Campus campus, Category category, Tag tag, String department,
                  String content, boolean hasImage, List<String> attachmentNames, String attachment,
                  List<String> unreadNames) {

        Notice {
            content = content == null ? "" : content;
            attachmentNames = attachmentNames == null ? List.of() : attachmentNames;
            unreadNames = unreadNames == null ? List.of() : unreadNames;
        }
    }

    record Schedule(String contents, LocalDate start, LocalDate end) {
    }

    /** @param weekday 평일 아침, 점심, 저녁의 운영 시간. 운영하지 않으면 null */
    record CafeteriaData(String name, Campus campus, Integer sequence, List<String> weekday, List<String> weekend,
                         List<MenuData> menus) {

        CafeteriaData {
            menus = menus == null ? List.of() : menus;
        }
    }

    record MenuData(LocalDate date, MealType meal, String menus) {
    }

    record ClubData(String name, com.woopaca.univclub.club.domain.Campus campus,
                    com.woopaca.univclub.club.domain.Category category, String tag, String introduction) {
    }
}
