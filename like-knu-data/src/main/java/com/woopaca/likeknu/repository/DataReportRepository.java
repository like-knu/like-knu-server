package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.DataReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;

public interface DataReportRepository extends JpaRepository<DataReport, Long> {

    long countByDeviceIdAndCreatedAtGreaterThanEqual(String deviceId, LocalDateTime from);
}
