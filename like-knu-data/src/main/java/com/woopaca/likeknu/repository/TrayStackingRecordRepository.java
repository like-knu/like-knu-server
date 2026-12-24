package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.TrayStackingRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TrayStackingRecordRepository extends JpaRepository<TrayStackingRecord, Long> {

    List<TrayStackingRecord> findAllByWeekStart(LocalDate weekStart);

    Optional<TrayStackingRecord> findByDeviceIdAndWeekStart(String deviceId, LocalDate weekStart);
}
