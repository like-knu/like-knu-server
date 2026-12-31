package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 한 판에 한 줄. 몇 판을 하고 다시 돌아오는지 분석할 때 쓰며, 순위에는 쓰지 않는다.
 */
@Getter
@Table(
        name = "tray_stacking_round",
        uniqueConstraints = @UniqueConstraint(name = "uk_tray_stacking_round_round_id", columnNames = "round_id")
)
@Entity
public class TrayStackingRound {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "round_id", nullable = false, length = 36)
    private String roundId;

    @Column(name = "device_id", nullable = false, length = 36)
    private String deviceId;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    /** 기록을 받지 못한 판은 null. 앱은 한 층도 쌓지 못한 판과 도중에 나간 판의 기록을 보내지 않는다. */
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "floors")
    private Integer floors;

    /** 딱 맞춘 횟수 */
    @Column(name = "perfects")
    private Integer perfects;

    protected TrayStackingRound() {
    }

    public TrayStackingRound(String roundId, String deviceId, LocalDateTime startedAt) {
        this.roundId = roundId;
        this.deviceId = deviceId;
        this.startedAt = startedAt;
    }

    /** 앱이 같은 기록을 다시 보내면 처음 받은 것을 그대로 둔다. */
    public void finish(int floors, int perfects, LocalDateTime now) {
        if (finishedAt != null) {
            return;
        }
        this.floors = floors;
        this.perfects = perfects;
        this.finishedAt = now;
    }
}
