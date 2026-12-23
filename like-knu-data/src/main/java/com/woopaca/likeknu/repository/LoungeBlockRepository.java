package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.LoungeBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface LoungeBlockRepository extends JpaRepository<LoungeBlock, Long> {

    List<LoungeBlock> findAllByDeviceId(String deviceId);

    @Query("""
            SELECT b.deviceId
            FROM LoungeBlock b
            WHERE b.deviceId IN :deviceIds AND b.authorToken IN :authorTokens
            """)
    Set<String> findDeviceIdsBlockingAny(@Param("deviceIds") Collection<String> deviceIds,
                                         @Param("authorTokens") Collection<String> authorTokens);
}
