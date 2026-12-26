package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.DeviceNotification;
import com.woopaca.likeknu.entity.DeviceNotificationId;
import com.woopaca.likeknu.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

public interface DeviceNotificationRepository extends JpaRepository<DeviceNotification, DeviceNotificationId> {

    @Query("""
            SELECT dn
            FROM DeviceNotification dn
            JOIN FETCH dn.notification n
            WHERE dn.device = :device AND n.notificationDate >= :fromDate
              AND (n.expiresAt IS NULL OR n.expiresAt > :now)
            """)
    Page<DeviceNotification> findVisibleByDevice(@Param("device") Device device,
                                                 @Param("fromDate") LocalDateTime fromDate,
                                                 @Param("now") LocalDateTime now,
                                                 Pageable pageable);

    Optional<DeviceNotification> findByDeviceAndNotification(Device device, Notification notification);

    @Query("""
            SELECT COUNT(dn) > 0
            FROM DeviceNotification dn
            JOIN dn.notification n
            WHERE dn.device = :device AND dn.read = false AND n.notificationDate >= :fromDate
              AND (n.expiresAt IS NULL OR n.expiresAt > :now)
            """)
    boolean existsVisibleUnreadByDevice(@Param("device") Device device,
                                        @Param("fromDate") LocalDateTime fromDate,
                                        @Param("now") LocalDateTime now);

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE DeviceNotification dn
            SET dn.read = true
            WHERE dn.device = :device AND dn.read = false
            """)
    int markAllAsReadByDevice(@Param("device") Device device);

    @Query("""
            SELECT DISTINCT dn.device.id
            FROM DeviceNotification dn
            JOIN dn.notification n
            WHERE n.type = :type AND n.targetId IN :targetIds
              AND dn.pushed = true AND n.notificationDate > :since
            """)
    Set<String> findDeviceIdsPushedSince(@Param("type") NotificationType type,
                                         @Param("targetIds") Collection<String> targetIds,
                                         @Param("since") LocalDateTime since);

    @Query("SELECT DISTINCT dn.device.id FROM DeviceNotification dn WHERE dn.notification.id IN :notificationIds")
    Set<String> findDeviceIdsByNotificationIds(@Param("notificationIds") Collection<String> notificationIds);

    @Modifying(flushAutomatically = true)
    @Query("""
            DELETE FROM DeviceNotification dn
            WHERE dn.notification.id IN (
                SELECT n.id FROM Notification n WHERE n.type = :type AND n.targetId IN :targetIds
            )
            """)
    void deleteAllByTarget(@Param("type") NotificationType type, @Param("targetIds") Collection<String> targetIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM DeviceNotification dn
            WHERE dn.notification.id IN (
                SELECT n.id FROM Notification n WHERE n.type = :type AND n.notificationDate < :before
            )
            """)
    void deleteByTypeAndDateBefore(@Param("type") NotificationType type, @Param("before") LocalDateTime before);
}
