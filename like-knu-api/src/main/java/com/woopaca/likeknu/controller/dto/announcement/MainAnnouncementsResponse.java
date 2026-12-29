package com.woopaca.likeknu.controller.dto.announcement;

import com.woopaca.likeknu.entity.Announcement;
import lombok.Builder;

import java.time.LocalDate;

@Builder
public record MainAnnouncementsResponse(String announcementId, String announcementTitle, String announcementUrl,
                                        LocalDate announcementDate) {

    public static MainAnnouncementsResponse of(Announcement announcement) {
        return MainAnnouncementsResponse.builder()
                .announcementId(announcement.getId())
                .announcementTitle(announcement.getAnnouncementTitle())
                .announcementUrl(announcement.getAnnouncementUrl())
                .announcementDate(announcement.getAnnouncementDate())
                .build();
    }
}
