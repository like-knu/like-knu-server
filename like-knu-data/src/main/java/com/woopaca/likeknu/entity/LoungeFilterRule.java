package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.LoungeFilterRuleType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Table(
        name = "lounge_filter_rule",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_filter_rule_type_pattern",
                columnNames = {"type", "pattern"}
        )
)
@Entity
public class LoungeFilterRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pattern", nullable = false, length = 100)
    private String pattern;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private LoungeFilterRuleType type;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungeFilterRule() {
    }

    @Builder
    public LoungeFilterRule(String pattern, LoungeFilterRuleType type, boolean active) {
        this.pattern = pattern;
        this.type = type;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }
}
