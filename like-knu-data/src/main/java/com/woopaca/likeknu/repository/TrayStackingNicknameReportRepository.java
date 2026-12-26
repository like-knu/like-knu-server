package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface TrayStackingNicknameReportRepository extends JpaRepository<TrayStackingNicknameReport, Long> {

    boolean existsByDeviceIdAndNicknameAndReporterDeviceId(String deviceId, String nickname, String reporterDeviceId);

    int countByDeviceIdAndNickname(String deviceId, String nickname);

    int countByDeviceIdAndNicknameAndHandledFalse(String deviceId, String nickname);

    boolean existsByDeviceIdAndNicknameAndNicknameBlockedTrue(String deviceId, String nickname);

    List<TrayStackingNicknameReport> findAllByDeviceIdAndNickname(String deviceId, String nickname);

    @Query("SELECT COUNT(DISTINCT CONCAT(r.deviceId, ':', r.nickname)) FROM TrayStackingNicknameReport r WHERE r.handled = false")
    long countUnhandledNicknames();

    /** 닉네임마다 가장 최근 신고 하나씩. 처리하지 않은 신고가 하나라도 있는 닉네임만 찾는다. */
    @Query("""
            SELECT MAX(r.id)
            FROM TrayStackingNicknameReport r
            GROUP BY r.deviceId, r.nickname
            HAVING SUM(CASE WHEN r.handled = false THEN 1 ELSE 0 END) > 0
            ORDER BY MAX(r.id) DESC
            """)
    Slice<Long> findUnhandledLatestIds(Pageable pageable);

    @Query("""
            SELECT MAX(r.id)
            FROM TrayStackingNicknameReport r
            GROUP BY r.deviceId, r.nickname
            HAVING SUM(CASE WHEN r.handled = false THEN 1 ELSE 0 END) = 0
            ORDER BY MAX(r.id) DESC
            """)
    Slice<Long> findHandledLatestIds(Pageable pageable);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM TrayStackingNicknameReport e WHERE e.createdAt < :before")
    int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);
}
