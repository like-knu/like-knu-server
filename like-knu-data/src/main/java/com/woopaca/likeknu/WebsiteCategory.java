package com.woopaca.likeknu;

import lombok.Getter;

@Getter
public enum WebsiteCategory {

    ACADEMIC("academic"),
    SUPPORT("support"),
    COLLEGE("college");

    private final String key;

    WebsiteCategory(String key) {
        this.key = key;
    }
}
