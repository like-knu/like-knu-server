package com.woopaca.likeknu.controller.dto.website;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.WebsiteNotice;
import com.woopaca.likeknu.entity.Website;
import lombok.Builder;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Builder
public record WebsiteResponse(
        String id,
        String title,
        String description,
        String url,
        WebsiteNotice notice,
        String category,
        String campus,
        List<String> keywords
) {

    public static WebsiteResponse of(Website website) {
        Campus websiteCampus = website.getCampus();
        String campusKey = (websiteCampus == null || websiteCampus == Campus.ALL)
                ? null
                : websiteCampus.name().toLowerCase(Locale.ROOT);

        List<String> keywordList = StringUtils.hasText(website.getKeywords())
                ? Arrays.stream(website.getKeywords().split(","))
                        .map(String::trim)
                        .filter(StringUtils::hasText)
                        .toList()
                : List.of();

        return WebsiteResponse.builder()
                .id(website.getCode())
                .title(website.getTitle())
                .description(website.getDescription())
                .url(website.getUrl())
                .notice(website.getNotice())
                .category(website.getCategory().getKey())
                .campus(campusKey)
                .keywords(keywordList)
                .build();
    }
}
