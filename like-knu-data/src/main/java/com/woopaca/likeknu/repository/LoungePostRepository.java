package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.LoungePost;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface LoungePostRepository extends JpaRepository<LoungePost, Long> {

    List<LoungePost> findAllByDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(
            LocalDateTime since
    );

    List<LoungePost> findAllByCampusAndDeletedFalseAndHiddenFalseAndCreatedAtGreaterThanEqualOrderByCreatedAtDescIdDesc(
            Campus campus, LocalDateTime since
    );

    Optional<LoungePost> findFirstByDeviceIdOrderByCreatedAtDescIdDesc(String deviceId);

    /**
     * 리액션 토글, 신고처럼 카운터를 갱신하는 작업을 글 단위로 직렬화하기 위해 행 잠금(SELECT ... FOR UPDATE)을 건다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM LoungePost p WHERE p.id = :id")
    Optional<LoungePost> findByIdForUpdate(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM LoungePost e WHERE e.createdAt < :before")
    int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);
}
