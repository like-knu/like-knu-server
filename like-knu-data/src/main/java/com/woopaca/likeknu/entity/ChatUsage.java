package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.ChatMessageStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 질문 하나에 쓴 토큰과 비용. 대화나 기기를 지워도 횟수와 예산 계산이 달라지지 않게 다른 엔티티와 잇지 않는다.
 */
@Getter
@Table(name = "chat_usage")
@Entity
public class ChatUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_id", nullable = false, unique = true)
    private Long messageId;

    /** 90일이 지나면 비운다. */
    @Column(name = "device_id", length = 36)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private ChatMessageStatus status;

    @Column(name = "model", nullable = false, length = 50)
    private String model;

    /** 캐시에서 읽거나 캐시에 쓴 토큰은 빠져 있다. */
    @Column(name = "input_tokens", nullable = false)
    private long inputTokens;

    @Column(name = "output_tokens", nullable = false)
    private long outputTokens;

    @Column(name = "cache_read_tokens", nullable = false)
    private long cacheReadTokens;

    @Column(name = "cache_write_tokens", nullable = false)
    private long cacheWriteTokens;

    /** 달러. 답변을 만드는 동안에는 미리 잡아 둔 금액이다. */
    @Column(name = "cost", nullable = false, precision = 12, scale = 8)
    private BigDecimal cost;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected ChatUsage() {
    }

    public ChatUsage(Long messageId, String deviceId, String model, BigDecimal reservedCost, LocalDateTime now) {
        this.messageId = messageId;
        this.deviceId = deviceId;
        this.status = ChatMessageStatus.IN_PROGRESS;
        this.model = model;
        this.cost = reservedCost;
        this.createdAt = now;
    }

    public void finish(ChatMessageStatus status, long inputTokens, long outputTokens,
                       long cacheReadTokens, long cacheWriteTokens, BigDecimal cost) {
        this.status = status;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.cacheReadTokens = cacheReadTokens;
        this.cacheWriteTokens = cacheWriteTokens;
        this.cost = cost;
    }

    /** 서버가 꺼져 끝내지 못한 답변. 쓴 토큰을 알 수 없어 미리 잡아 둔 금액을 남긴다. */
    public void interrupt() {
        this.status = ChatMessageStatus.FAILED;
    }
}
