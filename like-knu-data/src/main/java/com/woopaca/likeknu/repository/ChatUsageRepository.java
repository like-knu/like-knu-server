package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.entity.ChatUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChatUsageRepository extends JpaRepository<ChatUsage, Long> {

    Optional<ChatUsage> findByMessageId(Long messageId);

    List<ChatUsage> findByDeviceIdAndCreatedAtGreaterThanEqual(String deviceId, LocalDateTime from);

    @Query("SELECT COALESCE(SUM(u.cost), 0) FROM ChatUsage u WHERE u.createdAt >= :from")
    BigDecimal sumCostFrom(@Param("from") LocalDateTime from);

    /** 날짜와 상태마다 센 질문 수와 비용 */
    @Query("""
            SELECT CAST(u.createdAt AS LocalDate) AS day, u.status AS status, COUNT(u) AS questions, SUM(u.cost) AS cost
            FROM ChatUsage u
            WHERE u.createdAt >= :from
            GROUP BY CAST(u.createdAt AS LocalDate), u.status
            """)
    List<DailyTotal> findDailyTotals(@Param("from") LocalDateTime from);

    /**
     * @param limit 하루 질문 횟수. 완료하거나 중지한 답변이 이만큼이면 횟수를 모두 쓴 기기로 센다.
     * @param unlimitedDevices 횟수를 제한하지 않는 기기. 횟수를 모두 쓴 기기로 세지 않는다.
     */
    @Query("""
            SELECT d.day AS day, COUNT(d.deviceId) AS devices,
                   SUM(CASE WHEN d.counted >= :limit AND d.deviceId NOT IN :unlimitedDevices THEN 1 ELSE 0 END) AS limitedDevices
            FROM (SELECT CAST(u.createdAt AS LocalDate) AS day, u.deviceId AS deviceId,
                         SUM(CASE WHEN u.status IN (COMPLETED, STOPPED) THEN 1 ELSE 0 END) AS counted
                  FROM ChatUsage u
                  WHERE u.createdAt >= :from AND u.deviceId IS NOT NULL
                  GROUP BY CAST(u.createdAt AS LocalDate), u.deviceId) d
            GROUP BY d.day
            """)
    List<DailyDevices> findDailyDevices(@Param("from") LocalDateTime from, @Param("limit") long limit,
                                        @Param("unlimitedDevices") Collection<String> unlimitedDevices);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ChatUsage u SET u.deviceId = NULL WHERE u.createdAt < :before AND u.deviceId IS NOT NULL")
    int clearDeviceIds(@Param("before") LocalDateTime before);

    interface DailyTotal {

        LocalDate getDay();

        ChatMessageStatus getStatus();

        long getQuestions();

        BigDecimal getCost();
    }

    interface DailyDevices {

        LocalDate getDay();

        long getDevices();

        long getLimitedDevices();
    }
}
