package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.CampusPlaceFacility;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampusPlaceFacilityRepository extends JpaRepository<CampusPlaceFacility, Long> {

    List<CampusPlaceFacility> findAllByActiveTrueOrderByFloorDescDisplayOrderAscIdAsc();
}
