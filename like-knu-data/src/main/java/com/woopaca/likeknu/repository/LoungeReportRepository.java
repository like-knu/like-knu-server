package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.entity.LoungeReport;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoungeReportRepository extends JpaRepository<LoungeReport, Long> {

    boolean existsByTargetTypeAndTargetIdAndReporterDeviceId(
            LoungeReportTargetType targetType, Long targetId, String reporterDeviceId
    );
}
