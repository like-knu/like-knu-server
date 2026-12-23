package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.ScheduleAlarmRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduleAlarmRuleRepository extends JpaRepository<ScheduleAlarmRule, Long> {

    List<ScheduleAlarmRule> findAllByActiveTrueOrderById();
}
