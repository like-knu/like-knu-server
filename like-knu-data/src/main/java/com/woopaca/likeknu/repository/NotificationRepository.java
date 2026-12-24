package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.NotificationType;
import com.woopaca.likeknu.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, String> {

    List<Notification> findAllByTypeInAndNotificationDateAfter(Collection<NotificationType> types, LocalDateTime since);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Notification n WHERE n.type = :type AND n.targetId IN :targetIds")
    void deleteAllByTarget(@Param("type") NotificationType type, @Param("targetIds") Collection<String> targetIds);
}
