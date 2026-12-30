package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    String ANSWERS_TO_REVIEW = """
            FROM ChatMessage m
            WHERE m.role = com.woopaca.likeknu.ChatRole.ASSISTANT
              AND m.reviewed = :reviewed
              AND (m.status <> com.woopaca.likeknu.ChatMessageStatus.IN_PROGRESS OR m.createdAt < :expiredBefore)
              AND (:filter = 'ALL'
                OR (:filter = 'BAD' AND m.feedback = com.woopaca.likeknu.ChatFeedback.BAD)
                OR (:filter = 'FAILED' AND m.status IN (com.woopaca.likeknu.ChatMessageStatus.FAILED,
                                                        com.woopaca.likeknu.ChatMessageStatus.IN_PROGRESS))
                OR (:filter = 'NO_SOURCE' AND m.status = com.woopaca.likeknu.ChatMessageStatus.COMPLETED
                                          AND m.sources IS NULL)
                OR (:filter = 'DATE_OR_AMOUNT' AND regexp_like(m.content, :dateOrAmount)))
            """;

    List<ChatMessage> findByConversationOrderByIdAsc(ChatConversation conversation);

    List<ChatMessage> findByConversationOrderByIdDesc(ChatConversation conversation, Limit limit);

    Optional<ChatMessage> findByIdAndConversation_Device_IdAndConversation_DeletedFalse(Long id, String deviceId);

    @EntityGraph(attributePaths = "conversation")
    Optional<ChatMessage> findFirstByConversation_Device_IdAndConversation_DeletedFalseAndStatusAndCreatedAtAfterOrderByIdDesc(
            String deviceId, ChatMessageStatus status, LocalDateTime createdAt);

    @EntityGraph(attributePaths = "conversation")
    Optional<ChatMessage> findFirstByConversation_Device_IdAndConversation_DeletedFalseAndRoleOrderByIdDesc(
            String deviceId, ChatRole role);

    Optional<ChatMessage> findFirstByConversationAndRoleAndIdLessThanOrderByIdDesc(
            ChatConversation conversation, ChatRole role, Long id);

    long countByRoleAndStatusAndCreatedAtGreaterThanEqual(ChatRole role, ChatMessageStatus status, LocalDateTime from);

    long countByFeedbackAndCreatedAtGreaterThanEqual(ChatFeedback feedback, LocalDateTime from);

    /**
     * 어드민에서 확인할 답변이 있는 대화의 ID. 그런 답변이 최근에 나온 대화가 먼저 온다.
     *
     * @param expiredBefore 이보다 먼저 시작해 아직 진행 중이면 서버가 꺼져 실패한 답변으로 본다.
     */
    @Query(value = "SELECT m.conversation.id " + ANSWERS_TO_REVIEW + " GROUP BY m.conversation.id ORDER BY MAX(m.id) DESC",
            countQuery = "SELECT COUNT(DISTINCT m.conversation.id) " + ANSWERS_TO_REVIEW)
    Page<Long> findConversationIdsToReview(@Param("filter") String filter, @Param("reviewed") boolean reviewed,
                                           @Param("dateOrAmount") String dateOrAmount,
                                           @Param("expiredBefore") LocalDateTime expiredBefore, Pageable pageable);

    List<ChatMessage> findByConversation_IdInOrderByIdAsc(List<Long> conversationIds);

    /** @param seenBadIds 운영자가 본 화면에 '아쉬워요'로 나온 답변. 그 뒤에 '아쉬워요'를 받은 답변은 확인한 것으로 바꾸지 않는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE ChatMessage m
            SET m.reviewed = true
            WHERE m.id IN :ids AND m.role = com.woopaca.likeknu.ChatRole.ASSISTANT
              AND (m.feedback IS NULL OR m.feedback <> com.woopaca.likeknu.ChatFeedback.BAD OR m.id IN :seenBadIds)
            """)
    int markReviewed(@Param("ids") List<Long> ids, @Param("seenBadIds") List<Long> seenBadIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE ChatMessage m
            SET m.reviewed = false
            WHERE m.id IN :ids AND m.role = com.woopaca.likeknu.ChatRole.ASSISTANT
            """)
    int cancelReviewed(@Param("ids") List<Long> ids);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM ChatMessage m WHERE m.createdAt < :before")
    int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);
}
