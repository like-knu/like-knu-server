package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Website;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WebsiteRepository extends JpaRepository<Website, Long> {

    List<Website> findAllByActiveTrueOrderByDisplayOrderAscIdAsc();
}
