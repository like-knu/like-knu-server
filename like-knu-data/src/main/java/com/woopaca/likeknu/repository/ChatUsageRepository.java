package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.ChatUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ChatUsageRepository extends JpaRepository<ChatUsage, Long> {

    Optional<ChatUsage> findByMessageId(Long messageId);

    List<ChatUsage> findByDeviceIdAndCreatedAtGreaterThanEqual(String deviceId, LocalDateTime from);

    @Query("SELECT COALESCE(SUM(u.cost), 0) FROM ChatUsage u WHERE u.createdAt >= :from")
    BigDecimal sumCostFrom(@Param("from") LocalDateTime from);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE ChatUsage u SET u.deviceId = NULL WHERE u.createdAt < :before AND u.deviceId IS NOT NULL")
    int clearDeviceIds(@Param("before") LocalDateTime before);
}
