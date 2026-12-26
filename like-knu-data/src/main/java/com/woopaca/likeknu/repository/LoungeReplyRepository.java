package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.LoungeReply;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LoungeReplyRepository extends JpaRepository<LoungeReply, Long> {

    List<LoungeReply> findAllByPostIdInAndDeletedFalseAndHiddenFalseOrderByCreatedAtAscIdAsc(Collection<Long> postIds);

    @Query("SELECT r.id FROM LoungeReply r WHERE r.postId = :postId")
    List<Long> findIdsByPostId(@Param("postId") Long postId);

    Optional<LoungeReply> findFirstByDeviceIdOrderByCreatedAtDescIdDesc(String deviceId);

    Optional<LoungeReply> findFirstByPostIdAndDeviceIdOrderByIdAsc(Long postId, String deviceId);

    /**
     * 신고 카운터 갱신을 답글 단위로 직렬화하기 위해 행 잠금(SELECT ... FOR UPDATE)을 건다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM LoungeReply r WHERE r.id = :id")
    Optional<LoungeReply> findByIdForUpdate(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM LoungeReply e
            WHERE e.postId IN (SELECT p.id FROM LoungePost p WHERE p.createdAt < :before)
            """)
    int deleteByPostCreatedAtBefore(@Param("before") LocalDateTime before);
}
