package com.woopaca.likeknu;

import java.util.List;
import java.util.Map;

public record WebsiteNotice(
        String title,
        String description,
        List<NoticeItem> items,
        Map<String, String> campusKiosk
) {

    public record NoticeItem(String label, String detail) {
    }
}
