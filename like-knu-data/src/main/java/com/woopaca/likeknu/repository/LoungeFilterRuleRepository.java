package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.LoungeFilterRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoungeFilterRuleRepository extends JpaRepository<LoungeFilterRule, Long> {

    List<LoungeFilterRule> findAllByActiveTrue();
}
