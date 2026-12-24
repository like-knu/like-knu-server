package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.TrayStackingPlayer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TrayStackingPlayerRepository extends JpaRepository<TrayStackingPlayer, String> {

    boolean existsByNickname(String nickname);

    /**
     * 닉네임 변경과 신고가 겹쳐도 차례로 처리하기 위해 행 잠금(SELECT ... FOR UPDATE)을 건다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM TrayStackingPlayer p WHERE p.deviceId = :deviceId")
    Optional<TrayStackingPlayer> findByIdForUpdate(@Param("deviceId") String deviceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM TrayStackingPlayer p WHERE p.nickname = :nickname")
    Optional<TrayStackingPlayer> findByNicknameForUpdate(@Param("nickname") String nickname);
}
