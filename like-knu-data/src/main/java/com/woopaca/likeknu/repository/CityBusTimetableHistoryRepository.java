package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.CityBusTimetableHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CityBusTimetableHistoryRepository extends JpaRepository<CityBusTimetableHistory, Long> {

    Optional<CityBusTimetableHistory> findFirstByRouteIdOrderByIdDesc(String routeId);
}
