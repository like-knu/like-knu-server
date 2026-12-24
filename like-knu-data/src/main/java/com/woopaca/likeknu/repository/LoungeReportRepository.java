package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.entity.LoungeReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LoungeReportRepository extends JpaRepository<LoungeReport, Long> {

    boolean existsByTargetTypeAndTargetIdAndReporterDeviceId(
            LoungeReportTargetType targetType, Long targetId, String reporterDeviceId
    );

    List<LoungeReport> findAllByTargetTypeAndTargetIdOrderByIdDesc(LoungeReportTargetType targetType, Long targetId);

    @Query("SELECT COUNT(DISTINCT r.targetId) FROM LoungeReport r WHERE r.handled = false AND r.targetType = :targetType")
    long countUnhandledTargets(@Param("targetType") LoungeReportTargetType targetType);

    /** 처리하지 않은 신고가 하나라도 있는 글과 답글. 최근에 신고된 순서다. */
    @Query("""
            SELECT r.targetType AS targetType, r.targetId AS targetId
            FROM LoungeReport r
            GROUP BY r.targetType, r.targetId
            HAVING SUM(CASE WHEN r.handled = false THEN 1 ELSE 0 END) > 0
            ORDER BY MAX(r.id) DESC
            """)
    Slice<Target> findUnhandledTargets(Pageable pageable);

    @Query("""
            SELECT r.targetType AS targetType, r.targetId AS targetId
            FROM LoungeReport r
            GROUP BY r.targetType, r.targetId
            HAVING SUM(CASE WHEN r.handled = false THEN 1 ELSE 0 END) = 0
            ORDER BY MAX(r.id) DESC
            """)
    Slice<Target> findHandledTargets(Pageable pageable);

    interface Target {

        LoungeReportTargetType getTargetType();

        Long getTargetId();
    }
}
