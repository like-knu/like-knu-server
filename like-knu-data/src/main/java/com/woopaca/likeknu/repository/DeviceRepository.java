package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

public interface DeviceRepository extends JpaRepository<Device, String> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Device d SET d.expoPushToken = NULL WHERE d.expoPushToken IN :tokens")
    int clearExpoPushTokens(@Param("tokens") Collection<String> tokens);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Device d SET d.expoPushToken = NULL WHERE d.expoPushToken = :token AND d.id <> :deviceId")
    int clearExpoPushTokenOfOtherDevices(@Param("token") String token, @Param("deviceId") String deviceId);
}
