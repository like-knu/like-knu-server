package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Device;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

public interface DeviceRepository extends JpaRepository<Device, String> {

    /**
     * 같은 기기의 요청이 겹쳐 들어와도 차례로 처리하기 위해 행 잠금(SELECT ... FOR UPDATE)을 건다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM Device d WHERE d.id = :id")
    Optional<Device> findByIdForUpdate(@Param("id") String id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Device d SET d.expoPushToken = NULL WHERE d.expoPushToken IN :tokens")
    int clearExpoPushTokens(@Param("tokens") Collection<String> tokens);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Device d SET d.expoPushToken = NULL WHERE d.expoPushToken = :token AND d.id <> :deviceId")
    int clearExpoPushTokenOfOtherDevices(@Param("token") String token, @Param("deviceId") String deviceId);

    /** 기기에 딸린 설정, 알림, 북마크, 게임 기록 등은 DB의 ON DELETE CASCADE로 함께 지워진다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Device d WHERE COALESCE(d.lastVisitedAt, d.registeredAt) < :before")
    int deleteByLastVisitedAtBefore(@Param("before") LocalDateTime before);
}
