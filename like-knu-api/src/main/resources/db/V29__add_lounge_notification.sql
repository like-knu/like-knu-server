-- 라운지 답글 알림 수신 여부
ALTER TABLE device
    ADD COLUMN lounge_notification TINYINT(1) NOT NULL DEFAULT 1;

-- 알림 내역에만 남기고 푸시는 생략한 알림을 구분한다.
ALTER TABLE device_notification
    ADD COLUMN pushed TINYINT(1) NOT NULL DEFAULT 1;

-- 이 시각이 지나면 알림 내역에서 보여주지 않는다. NULL이면 기본 보관 기간을 따른다.
ALTER TABLE notification
    ADD COLUMN expires_at DATETIME NULL;

CREATE INDEX idx_notification_target ON notification (target_id);

-- 차단한 라운지 작성자. 차단한 사람의 답글은 푸시로 보내지 않는다.
CREATE TABLE IF NOT EXISTS lounge_block
(
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    device_id    VARCHAR(36) NOT NULL,
    author_token VARCHAR(32) NOT NULL,
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_block_device_author UNIQUE (device_id, author_token),
    CONSTRAINT fk_lounge_block_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);
