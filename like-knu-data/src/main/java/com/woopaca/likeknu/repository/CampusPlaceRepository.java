package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.CampusPlace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CampusPlaceRepository extends JpaRepository<CampusPlace, Long> {

    List<CampusPlace> findAllByActiveTrueOrderByIdAsc();
}
