-- 어드민에서 정한 챗봇 공개 비율. 바꿀 때마다 한 줄씩 쌓고 마지막 값을 쓴다.
-- percent: 챗봇을 열 기기의 비율(0~100)
CREATE TABLE IF NOT EXISTS chat_open_percent
(
    id         BIGINT   NOT NULL AUTO_INCREMENT,
    percent    INT      NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);
