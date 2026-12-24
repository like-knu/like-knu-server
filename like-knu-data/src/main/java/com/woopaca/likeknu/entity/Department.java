package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 학과, 학부, 전공. 홈페이지를 따로 운영하는 단위로 나눈다.
 */
@Getter
@Table(name = "department")
@Entity
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 50)
    private String name;

    @Column(name = "college", nullable = false, length = 30)
    private String college;

    @Column(name = "homepage_url", nullable = false, length = 200)
    private String homepageUrl;

    /** 공지 게시판의 목록 주소. 아직 확인하지 않은 학과는 null */
    @Column(name = "board_url", length = 200)
    private String boardUrl;

    /** 공지를 수집하는지 여부. false면 앱에서 홈페이지로 안내한다. */
    @Column(name = "collecting", nullable = false)
    private boolean collecting;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    /** 마지막으로 수집에 성공한 시각(한국 시간). null이면 아직 한 번도 수집하지 않았다. */
    @Column(name = "last_collected_at")
    private LocalDateTime lastCollectedAt;

    protected Department() {
    }

    @Builder
    public Department(String name, String college, String homepageUrl, String boardUrl, boolean collecting,
                      int displayOrder, LocalDateTime lastCollectedAt) {
        this.name = name;
        this.college = college;
        this.homepageUrl = homepageUrl;
        this.boardUrl = boardUrl;
        this.collecting = collecting;
        this.displayOrder = displayOrder;
        this.lastCollectedAt = lastCollectedAt;
    }

    public void markCollected(LocalDateTime collectedAt) {
        this.lastCollectedAt = collectedAt;
    }
}
