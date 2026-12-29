package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.CityBus;
import com.woopaca.likeknu.entity.Route;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CityBusRepository extends JpaRepository<CityBus, String> {

    @EntityGraph(attributePaths = "arrivalTimes")
    List<CityBus> findByRoutesContaining(Route route);

    @EntityGraph(attributePaths = "arrivalTimes")
    List<CityBus> findByIsRealtime(boolean isRealtime);

    List<CityBus> findByTagoStopIdIsNotNull();

    /** 경로에 연결되어 도착 정보를 수집해야 하는 버스 */
    @Query("SELECT DISTINCT b FROM Route r JOIN r.buses b WHERE b.tagoStopId IS NOT NULL AND b.isRealtime = true")
    List<CityBus> findCollectTargets();

    /** 경로에 연결되어 시간표를 갱신해야 하는 버스 */
    @Query("SELECT DISTINCT b FROM Route r JOIN r.buses b LEFT JOIN FETCH b.arrivalTimes "
            + "WHERE b.tagoStopId IS NOT NULL AND b.isRealtime = false")
    List<CityBus> findTimetableTargets();

    @EntityGraph(attributePaths = "arrivalTimes")
    List<CityBus> findByTagoStopId(String tagoStopId);
}
