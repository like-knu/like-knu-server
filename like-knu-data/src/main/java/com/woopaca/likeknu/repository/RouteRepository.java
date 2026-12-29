package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.RouteType;
import com.woopaca.likeknu.entity.Route;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RouteRepository extends JpaRepository<Route, String> {

    List<Route> findByCampus(Campus campus);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Route r WHERE r.id = :id")
    Optional<Route> findByIdForUpdate(@Param("id") String id);

    List<Route> findByCampusAndRouteType(Campus campus, RouteType routeType);

    @EntityGraph(attributePaths = "buses")
    List<Route> findByCampusAndDepartureStopCodeIsNotNull(Campus campus);

    /** 자동으로 갱신해야 하는데 아직 TAGO 버스가 연결되지 않은 경로가 있는지 */
    @Query("SELECT COUNT(r) > 0 FROM Route r WHERE r.departureStopCode IS NOT NULL "
            + "AND NOT EXISTS (SELECT b FROM r.buses b WHERE b.tagoStopId IS NOT NULL)")
    boolean existsRouteWithoutTagoBus();
}
