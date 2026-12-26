package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.CampusFacilityCategory;
import com.woopaca.likeknu.CampusPlaceType;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse.Facility;
import com.woopaca.likeknu.entity.CampusPlace;
import com.woopaca.likeknu.entity.CampusPlaceFacility;
import com.woopaca.likeknu.repository.CampusPlaceFacilityRepository;
import com.woopaca.likeknu.repository.CampusPlaceRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(CampusPlaceService.class)
class CampusPlaceServiceTest {

    @Autowired
    private CampusPlaceService campusPlaceService;

    @Autowired
    private CampusPlaceRepository campusPlaceRepository;

    @Autowired
    private CampusPlaceFacilityRepository campusPlaceFacilityRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("사용 중인 장소와 시설만 높은 층부터 반환한다")
    void getActivePlaces() {
        CampusPlace studentHall = savePlace("웅비학생회관", "학생회관, 웅비", true);
        CampusPlace field = savePlace("종합운동장", null, true);
        savePlace("철거된 건물", null, false);
        saveFacility(studentHall, -1, "창고", null, 10, true);
        saveFacility(studentHall, 1, "편의점", CampusFacilityCategory.CONVENIENCE, 20, true);
        saveFacility(studentHall, 1, "보건진료소", null, 10, true);
        saveFacility(studentHall, 2, "학생상담센터", null, 10, true);
        saveFacility(studentHall, 2, "없어진 사무실", null, 20, false);
        entityManager.flush();
        entityManager.clear();

        List<CampusPlaceResponse> places = campusPlaceService.getActivePlaces();

        assertThat(places).extracting(CampusPlaceResponse::name)
                .containsExactly(studentHall.getName(), field.getName());
        CampusPlaceResponse response = places.get(0);
        assertThat(response.campus()).isEqualTo("singwan");
        assertThat(response.type()).isEqualTo("building");
        assertThat(response.keywords()).containsExactly("학생회관", "웅비");
        assertThat(response.facilities()).containsExactly(
                new Facility(2, "학생상담센터", null),
                new Facility(1, "보건진료소", null),
                new Facility(1, "편의점", "convenience"),
                new Facility(-1, "창고", null));
        assertThat(places.get(1).keywords()).isEmpty();
        assertThat(places.get(1).facilities()).isEmpty();
    }

    private CampusPlace savePlace(String name, String keywords, boolean active) {
        return campusPlaceRepository.save(CampusPlace.builder()
                .campus(Campus.SINGWAN)
                .name(name)
                .type(CampusPlaceType.BUILDING)
                .latitude(new BigDecimal("36.4698948"))
                .longitude(new BigDecimal("127.1395066"))
                .keywords(keywords)
                .active(active)
                .build());
    }

    private void saveFacility(CampusPlace place, Integer floor, String name, CampusFacilityCategory category,
                              int displayOrder, boolean active) {
        campusPlaceFacilityRepository.save(CampusPlaceFacility.builder()
                .place(place)
                .floor(floor)
                .name(name)
                .category(category)
                .displayOrder(displayOrder)
                .active(active)
                .build());
    }
}
