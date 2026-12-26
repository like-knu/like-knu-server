package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.repository.CampusPlaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class CampusPlaceReportTargetFinder implements DataReportTargetFinder {

    private final CampusPlaceRepository campusPlaceRepository;

    @Override
    public DataReportTargetType targetType() {
        return DataReportTargetType.CAMPUS_PLACE;
    }

    @Override
    public Optional<DataReportTarget> find(String deviceId, String targetId) {
        try {
            return campusPlaceRepository.findById(Long.valueOf(targetId))
                    .map(place -> new DataReportTarget(place.getCampus(), place.getName()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
