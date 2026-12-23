package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.ScheduleAlarmTiming;
import com.woopaca.likeknu.entity.ScheduleAlarm;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ScheduleAlarmRepository extends JpaRepository<ScheduleAlarm, Long> {

    List<ScheduleAlarm> findAllByDevice_Id(String deviceId);

    @Query("SELECT a FROM ScheduleAlarm a JOIN FETCH a.device WHERE a.timing = :timing")
    List<ScheduleAlarm> findAllByTiming(@Param("timing") ScheduleAlarmTiming timing);
}
