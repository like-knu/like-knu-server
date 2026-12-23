CREATE TABLE IF NOT EXISTS meal_alarm
(
    id           BIGINT                                NOT NULL AUTO_INCREMENT,
    device_id    VARCHAR(36)                           NOT NULL,
    meal_type    ENUM ('BREAKFAST', 'LUNCH', 'DINNER') NOT NULL,
    cafeteria_id VARCHAR(60)                           NOT NULL,
    created_at   DATETIME                              NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_meal_alarm_device_meal UNIQUE (device_id, meal_type),
    CONSTRAINT fk_meal_alarm_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_meal_alarm_cafeteria FOREIGN KEY (cafeteria_id) REFERENCES cafeteria (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX idx_meal_alarm_meal_cafeteria ON meal_alarm (meal_type, cafeteria_id);

-- 발송 이력. 유니크 제약으로 같은 식당, 끼니의 알림이 하루에 한 번만 나가도록 보장한다.
CREATE TABLE IF NOT EXISTS meal_alarm_send
(
    id              BIGINT                                NOT NULL AUTO_INCREMENT,
    cafeteria_id    VARCHAR(60)                           NOT NULL,
    meal_type       ENUM ('BREAKFAST', 'LUNCH', 'DINNER') NOT NULL,
    send_date       DATE                                  NOT NULL,
    recipient_count INT                                   NOT NULL,
    created_at      DATETIME                              NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_meal_alarm_send_cafeteria_meal_date UNIQUE (cafeteria_id, meal_type, send_date)
);
