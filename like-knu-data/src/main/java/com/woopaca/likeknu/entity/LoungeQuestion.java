package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.LoungeQuestionDayType;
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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * questionDate가 있으면 그날에만, 없으면 dayType에 맞는 요일에 돌아가며 노출한다.
 * optionA와 optionB가 있으면 둘 중 하나를 고르는 투표 질문이다. 둘 다 있거나 둘 다 없다.
 */
@Getter
@Table(
        name = "lounge_question",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_question_question_date",
                columnNames = "question_date"
        )
)
@Entity
public class LoungeQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question", nullable = false, length = 60)
    private String question;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_type")
    private LoungeQuestionDayType dayType;

    @Column(name = "question_date")
    private LocalDate questionDate;

    @Column(name = "option_a", length = 20)
    private String optionA;

    @Column(name = "option_b", length = 20)
    private String optionB;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected LoungeQuestion() {
    }

    @Builder
    public LoungeQuestion(String question, LoungeQuestionDayType dayType, LocalDate questionDate,
                          String optionA, String optionB, boolean active) {
        this.question = question;
        this.dayType = dayType;
        this.questionDate = questionDate;
        this.optionA = optionA;
        this.optionB = optionB;
        this.active = active;
        this.createdAt = LocalDateTime.now();
    }

    public boolean isVotable() {
        return optionA != null && optionB != null;
    }
}
