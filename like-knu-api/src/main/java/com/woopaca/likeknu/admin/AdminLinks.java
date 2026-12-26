package com.woopaca.likeknu.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Slack 메시지에 붙이는 어드민 화면 링크 */
@Component
public class AdminLinks {

    private final String baseUrl;

    public AdminLinks(@Value("${admin.base-url:https://server.like-knu.com}") String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String reports() {
        return link("/admin/reports");
    }

    public String feedback() {
        return link("/admin/feedback");
    }

    public String chatFeedback() {
        return link("/admin/feedback?type=chat");
    }

    private String link(String path) {
        return String.format("<%s%s|어드민에서 처리하기>", baseUrl, path);
    }
}
