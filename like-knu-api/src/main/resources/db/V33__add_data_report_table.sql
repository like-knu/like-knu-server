-- 앱에 표시된 정보가 틀렸거나 빠졌다는 제보. 확인한 제보는 handled를 TRUE로 바꾼다.
-- target_type: 제보 대상의 종류 (CAMPUS_PLACE 등). target_id가 가리키는 테이블은 종류마다 다르다.
-- target_id, target_name: 찾는 대상이 없어서 보낸 제보면 NULL. 이름은 대상이 바뀌거나 지워져도 알 수 있게 제보 당시 값을 남긴다.
-- target_detail: 제보할 때 보고 있던 내용. 식당메뉴면 날짜
-- content: 유형만 고르고 보낼 수 있는 제보면 NULL
CREATE TABLE IF NOT EXISTS data_report
(
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    target_type   VARCHAR(30)  NOT NULL,
    target_id     VARCHAR(60),
    target_name   VARCHAR(100),
    target_detail VARCHAR(100),
    campus        VARCHAR(20)  NOT NULL,
    device_id     VARCHAR(36)  NOT NULL,
    reason        VARCHAR(20)  NOT NULL,
    content       VARCHAR(200),
    handled       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_data_report_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    INDEX idx_data_report_device_created (device_id, created_at),
    INDEX idx_data_report_target (target_type, target_id)
);
