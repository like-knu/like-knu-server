package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.LoungeReaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LoungeReactionRepository extends JpaRepository<LoungeReaction, Long> {

    List<LoungeReaction> findAllByPostIdIn(Collection<Long> postIds);

    Optional<LoungeReaction> findByPostIdAndDeviceId(Long postId, String deviceId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM LoungeReaction e
            WHERE e.postId IN (SELECT p.id FROM LoungePost p WHERE p.createdAt < :before)
            """)
    int deleteByPostCreatedAtBefore(@Param("before") LocalDateTime before);
}
