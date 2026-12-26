package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findByConversationOrderByIdAsc(ChatConversation conversation);

    List<ChatMessage> findByConversationOrderByIdDesc(ChatConversation conversation, Limit limit);

    Optional<ChatMessage> findByIdAndConversation_Device_Id(Long id, String deviceId);

    @EntityGraph(attributePaths = "conversation")
    Optional<ChatMessage> findFirstByConversation_Device_IdAndStatusAndCreatedAtAfterOrderByIdDesc(
            String deviceId, ChatMessageStatus status, LocalDateTime createdAt);

    @EntityGraph(attributePaths = "conversation")
    Optional<ChatMessage> findFirstByConversation_Device_IdAndRoleOrderByIdDesc(String deviceId, ChatRole role);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ChatMessage m WHERE m.conversation.id = :conversationId")
    void deleteByConversationId(@Param("conversationId") Long conversationId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ChatMessage m WHERE m.createdAt < :before")
    int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);
}
