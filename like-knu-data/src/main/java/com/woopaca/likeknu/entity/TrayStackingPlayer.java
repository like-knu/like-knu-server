package com.woopaca.likeknu.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.domain.Persistable;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 새 판을 시작하는 사이에 신고로 닉네임이 바뀌어도 서로 덮어쓰지 않도록 바뀐 컬럼만 저장한다.
 */
@DynamicUpdate
@Getter
@Table(
        name = "tray_stacking_player",
        uniqueConstraints = @UniqueConstraint(name = "uk_tray_stacking_player_nickname", columnNames = "nickname")
)
@Entity
public class TrayStackingPlayer implements Persistable<String> {

    public static final int NICKNAME_RESET_REPORT_THRESHOLD = 5;

    @Id
    @Column(name = "device_id", length = 36)
    private String deviceId;

    @Column(name = "nickname", nullable = false, length = 40)
    private String nickname;

    /** 자동으로 정해진 닉네임을 바꾼 적이 없으면 null */
    @Column(name = "nickname_changed_at")
    private LocalDateTime nicknameChangedAt;

    /** 지금 닉네임이 신고된 횟수 */
    @Column(name = "nickname_report_count", nullable = false)
    private int nicknameReportCount;

    /** 가장 최근에 시작한 판 */
    @Column(name = "round_id", nullable = false, length = 36)
    private String roundId;

    @Column(name = "round_started_at", nullable = false)
    private LocalDateTime roundStartedAt;

    @Transient
    private boolean isNew = true;

    protected TrayStackingPlayer() {
    }

    public TrayStackingPlayer(String deviceId, String nickname) {
        this.deviceId = deviceId;
        this.nickname = nickname;
    }

    public void startRound(String roundId, LocalDateTime startedAt) {
        this.roundId = roundId;
        this.roundStartedAt = startedAt;
    }

    public boolean canChangeNicknameOn(LocalDate date) {
        return nicknameChangedAt == null || nicknameChangedAt.toLocalDate().isBefore(date);
    }

    /** @param reportCount 새 닉네임이 전에 신고되고 아직 처리되지 않은 횟수. 다른 닉네임으로 바꿨다가 돌아와도 이어서 센다. */
    public void changeNickname(String nickname, int reportCount, LocalDateTime now) {
        this.nickname = nickname;
        this.nicknameChangedAt = now;
        this.nicknameReportCount = reportCount;
    }

    public void clearNicknameReports() {
        this.nicknameReportCount = 0;
    }

    public int registerNicknameReport() {
        return ++nicknameReportCount;
    }

    @Override
    public String getId() {
        return deviceId;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }
}
