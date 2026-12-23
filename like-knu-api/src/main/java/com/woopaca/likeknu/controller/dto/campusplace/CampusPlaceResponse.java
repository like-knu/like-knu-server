package com.woopaca.likeknu.controller.dto.campusplace;

import com.woopaca.likeknu.entity.CampusPlace;
import com.woopaca.likeknu.entity.CampusPlaceFacility;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public record CampusPlaceResponse(
        Long id,
        String campus,
        String name,
        String type,
        BigDecimal latitude,
        BigDecimal longitude,
        List<String> keywords,
        List<Facility> facilities
) {

    public record Facility(Integer floor, String name, String category) {

        private static Facility of(CampusPlaceFacility facility) {
            return new Facility(
                    facility.getFloor(),
                    facility.getName(),
                    facility.getCategory() == null ? null : facility.getCategory().name().toLowerCase(Locale.ROOT)
            );
        }
    }

    public static CampusPlaceResponse of(CampusPlace place, List<CampusPlaceFacility> facilities) {
        return new CampusPlaceResponse(
                place.getId(),
                place.getCampus().name().toLowerCase(Locale.ROOT),
                place.getName(),
                place.getType().name().toLowerCase(Locale.ROOT),
                place.getLatitude(),
                place.getLongitude(),
                splitKeywords(place.getKeywords()),
                facilities.stream()
                        .map(Facility::of)
                        .toList()
        );
    }

    private static List<String> splitKeywords(String keywords) {
        if (!StringUtils.hasText(keywords)) {
            return List.of();
        }
        return Arrays.stream(keywords.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }
}
