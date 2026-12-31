package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.TrayStackingRound;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

public interface TrayStackingRoundRepository extends JpaRepository<TrayStackingRound, Long> {

    Optional<TrayStackingRound> findByRoundId(String roundId);

    long countByDeviceIdAndStartedAtGreaterThanEqual(String deviceId, LocalDateTime from);
}
