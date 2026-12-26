package com.woopaca.likeknu.service.datareport;

import com.woopaca.likeknu.DataReportTargetType;
import com.woopaca.likeknu.repository.CafeteriaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class CafeteriaReportTargetFinder implements DataReportTargetFinder {

    private final CafeteriaRepository cafeteriaRepository;

    @Override
    public DataReportTargetType targetType() {
        return DataReportTargetType.CAFETERIA;
    }

    @Override
    public Optional<DataReportTarget> find(String deviceId, String targetId) {
        return cafeteriaRepository.findById(targetId)
                .map(cafeteria -> new DataReportTarget(cafeteria.getCampus(), cafeteria.getCafeteriaName()));
    }
}
