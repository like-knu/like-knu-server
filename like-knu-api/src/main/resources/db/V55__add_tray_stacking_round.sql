-- 식판 쌓기 한 판에 한 줄. 몇 판을 하고 다시 돌아오는지 분석할 때 쓴다.
-- finished_at, floors, perfects: 기록을 받지 못한 판은 NULL. 앱은 한 층도 쌓지 못한 판과 도중에 나간 판의 기록을 보내지 않는다.
CREATE TABLE IF NOT EXISTS tray_stacking_round
(
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    round_id    VARCHAR(36) NOT NULL,
    device_id   VARCHAR(36) NOT NULL,
    started_at  DATETIME(3) NOT NULL,
    finished_at DATETIME(3),
    floors      INT,
    perfects    INT,
    PRIMARY KEY (id),
    CONSTRAINT uk_tray_stacking_round_round_id UNIQUE (round_id),
    CONSTRAINT fk_tray_stacking_round_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    INDEX idx_tray_stacking_round_device_started_at (device_id, started_at),
    INDEX idx_tray_stacking_round_started_at (started_at)
);
