package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.ChatFeedback;
import com.woopaca.likeknu.ChatMessageStatus;
import com.woopaca.likeknu.ChatRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Table(name = "chat_message")
@Entity
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false)
    private ChatConversation conversation;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "role", nullable = false, length = 20)
    private ChatRole role;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private ChatMessageStatus status;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    /** 답변에 사용한 앱 화면 정보(JSON 배열). 질문이면 학생이 질문할 때 보고 있던 공지 */
    @Column(name = "sources", columnDefinition = "TEXT")
    private String sources;

    /** 답변에 대한 학생의 평가. 평가하지 않았으면 null */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "feedback", length = 10)
    private ChatFeedback feedback;

    /** 운영자가 어드민에서 읽고 확인했는지 */
    @Column(name = "reviewed", nullable = false)
    private boolean reviewed;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ChatMessage() {
    }

    private ChatMessage(ChatConversation conversation, ChatRole role, ChatMessageStatus status, String content,
                        LocalDateTime now) {
        this.conversation = conversation;
        this.role = role;
        this.status = status;
        this.content = content;
        this.createdAt = now;
    }

    public static ChatMessage question(ChatConversation conversation, String content, LocalDateTime now) {
        return question(conversation, content, null, now);
    }

    /** @param sources 학생이 질문할 때 보고 있던 공지. 없으면 null */
    public static ChatMessage question(ChatConversation conversation, String content, String sources, LocalDateTime now) {
        ChatMessage question = new ChatMessage(conversation, ChatRole.USER, ChatMessageStatus.COMPLETED, content, now);
        question.sources = sources;
        return question;
    }

    public static ChatMessage pendingAnswer(ChatConversation conversation, LocalDateTime now) {
        return new ChatMessage(conversation, ChatRole.ASSISTANT, ChatMessageStatus.IN_PROGRESS, "", now);
    }

    public void finish(ChatMessageStatus status, String content, String sources) {
        this.status = status;
        this.content = content;
        this.sources = sources;
    }

    /**
     * 이미 확인한 답변이라도 아쉽다고 하면 다시 확인하게 한다.
     *
     * @param feedback 평가를 취소하면 null
     */
    public void evaluate(ChatFeedback feedback) {
        this.feedback = feedback;
        if (feedback == ChatFeedback.BAD) {
            this.reviewed = false;
        }
    }
}
