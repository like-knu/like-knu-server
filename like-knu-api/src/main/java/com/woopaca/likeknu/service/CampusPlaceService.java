package com.woopaca.likeknu.service;

import com.woopaca.likeknu.controller.dto.campusplace.CampusPlaceResponse;
import com.woopaca.likeknu.entity.CampusPlaceFacility;
import com.woopaca.likeknu.repository.CampusPlaceFacilityRepository;
import com.woopaca.likeknu.repository.CampusPlaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class CampusPlaceService {

    private final CampusPlaceRepository campusPlaceRepository;
    private final CampusPlaceFacilityRepository campusPlaceFacilityRepository;

    public List<CampusPlaceResponse> getActivePlaces() {
        Map<Long, List<CampusPlaceFacility>> facilitiesByPlaceId = campusPlaceFacilityRepository
                .findAllByActiveTrueOrderByFloorDescDisplayOrderAscIdAsc()
                .stream()
                .collect(Collectors.groupingBy(facility -> facility.getPlace().getId()));

        return campusPlaceRepository.findAllByActiveTrueOrderByIdAsc()
                .stream()
                .map(place -> CampusPlaceResponse.of(
                        place, facilitiesByPlaceId.getOrDefault(place.getId(), List.of())))
                .toList();
    }
}
