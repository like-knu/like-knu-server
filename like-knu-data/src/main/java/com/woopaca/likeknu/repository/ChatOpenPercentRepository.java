package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.ChatOpenPercent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatOpenPercentRepository extends JpaRepository<ChatOpenPercent, Long> {

    Optional<ChatOpenPercent> findFirstByOrderByIdDesc();

    List<ChatOpenPercent> findTop10ByOrderByIdDesc();
}
