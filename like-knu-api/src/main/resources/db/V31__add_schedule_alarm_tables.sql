-- 학사일정 알림을 받을 시점. 한 기기가 여러 시점을 고를 수 있고, 행이 없으면 알림을 받지 않는다.
CREATE TABLE IF NOT EXISTS schedule_alarm
(
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    device_id  VARCHAR(36) NOT NULL,
    timing     VARCHAR(20) NOT NULL,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_schedule_alarm_device_timing UNIQUE (device_id, timing),
    CONSTRAINT fk_schedule_alarm_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX idx_schedule_alarm_timing ON schedule_alarm (timing);

-- 알림을 보낼 학사일정. 일정 내용에 keyword가 들어 있으면 보낸다. 수정하면 서버 재시작 없이 다음 발송부터 적용된다.
-- deadline: 놓치면 안 되는 마감이 있는 일정. 마지막 날에도 알림을 보낸다.
CREATE TABLE IF NOT EXISTS schedule_alarm_rule
(
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    keyword    VARCHAR(40) NOT NULL,
    deadline   BOOLEAN     NOT NULL,
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_schedule_alarm_rule_keyword UNIQUE (keyword)
);

INSERT INTO schedule_alarm_rule (keyword, deadline)
VALUES ('수강신청', TRUE),
       ('수강포기', TRUE),
       ('등록', TRUE),
       ('성적열람', TRUE),
       ('복학원', TRUE),
       ('고사', FALSE);

-- 발송 이력. 유니크 제약으로 같은 시점의 알림이 하루에 한 번만 나가도록 보장한다.
CREATE TABLE IF NOT EXISTS schedule_alarm_send
(
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    timing          VARCHAR(20) NOT NULL,
    send_date       DATE        NOT NULL,
    recipient_count INT         NOT NULL,
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_schedule_alarm_send_timing_date UNIQUE (timing, send_date)
);
