-- 식판 쌓기 참가자. 닉네임은 처음에 자동으로 정해지고 참가자가 하루에 한 번 바꿀 수 있다.
-- nickname_changed_at: 바꾼 적이 없으면 NULL. nickname_report_count: 지금 닉네임이 신고된 횟수로, 5회가 되면 자동 닉네임으로 되돌린다.
-- round_id, round_started_at: 가장 최근에 시작한 판. 기록을 받을 때 걸린 시간에 비해 층수가 지나치지 않은지 확인한다.
CREATE TABLE IF NOT EXISTS tray_stacking_player
(
    device_id             VARCHAR(36) NOT NULL,
    nickname              VARCHAR(40) NOT NULL,
    nickname_changed_at   DATETIME,
    nickname_report_count INT         NOT NULL DEFAULT 0,
    round_id              VARCHAR(36) NOT NULL,
    round_started_at      DATETIME(3) NOT NULL,
    PRIMARY KEY (device_id),
    CONSTRAINT fk_tray_stacking_player_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT uk_tray_stacking_player_nickname UNIQUE (nickname)
);

-- 닉네임 신고. device_id는 신고받은 참가자다. 같은 닉네임은 한 번만 신고할 수 있다.
CREATE TABLE IF NOT EXISTS tray_stacking_nickname_report
(
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    device_id          VARCHAR(36) NOT NULL,
    nickname           VARCHAR(40) NOT NULL,
    reporter_device_id VARCHAR(36) NOT NULL,
    created_at         DATETIME    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tray_stacking_nickname_report UNIQUE (device_id, nickname, reporter_device_id),
    CONSTRAINT fk_tray_stacking_nickname_report_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

-- 한 사람당 한 주에 한 줄, 그 주에 가장 잘한 기록만 남긴다.
-- week_start: 그 주의 월요일. campus: 그 주에 처음 기록을 남길 때의 캠퍼스로, 한 주 동안 바뀌지 않는다.
CREATE TABLE IF NOT EXISTS tray_stacking_record
(
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    device_id  VARCHAR(36) NOT NULL,
    week_start DATE        NOT NULL,
    campus     VARCHAR(20) NOT NULL,
    floors     INT         NOT NULL,
    perfects   INT         NOT NULL,
    updated_at DATETIME    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_tray_stacking_record_device_week UNIQUE (device_id, week_start),
    CONSTRAINT fk_tray_stacking_record_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    INDEX idx_tray_stacking_record_week (week_start)
);
