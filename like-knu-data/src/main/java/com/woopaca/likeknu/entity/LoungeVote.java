package com.woopaca.likeknu.entity;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.LoungeVoteChoice;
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
 * 같은 질문이 몇 주 뒤에 다시 나오므로 질문과 날짜를 함께 기준으로 삼는다.
 */
@Getter
@Table(
        name = "lounge_vote",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_lounge_vote_device_question_date",
                columnNames = {"device_id", "question_id", "vote_date"}
        )
)
@Entity
public class LoungeVote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "vote_date", nullable = false)
    private LocalDate voteDate;

    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    /** 처음 투표할 때의 캠퍼스. 선택을 바꿔도 그대로 둔다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "campus", nullable = false)
    private Campus campus;

    @Enumerated(EnumType.STRING)
    @Column(name = "choice", nullable = false)
    private LoungeVoteChoice choice;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected LoungeVote() {
    }

    @Builder
    public LoungeVote(Long questionId, String deviceId, Campus campus, LoungeVoteChoice choice, LocalDateTime createdAt) {
        this.questionId = questionId;
        this.voteDate = createdAt.toLocalDate();
        this.deviceId = deviceId;
        this.campus = campus;
        this.choice = choice;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public String chosenOptionOf(LoungeQuestion question) {
        return choice == LoungeVoteChoice.A ? question.getOptionA() : question.getOptionB();
    }

    public void changeChoice(LoungeVoteChoice choice, LocalDateTime now) {
        if (this.choice == choice) {
            return;
        }
        this.choice = choice;
        this.updatedAt = now;
    }
}
