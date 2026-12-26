package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.ChatConversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface ChatConversationRepository extends JpaRepository<ChatConversation, Long> {

    Optional<ChatConversation> findByPublicIdAndDevice_Id(String publicId, String deviceId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ChatConversation c WHERE c.id = :id")
    void deleteConversation(@Param("id") Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ChatConversation c WHERE c.lastUsedAt < :before")
    int deleteByLastUsedAtBefore(@Param("before") LocalDateTime before);
}
