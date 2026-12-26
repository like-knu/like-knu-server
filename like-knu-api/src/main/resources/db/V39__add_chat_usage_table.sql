-- 챗봇 질문별 사용량. 하루 횟수와 예산을 계산한다.
-- 대화나 기기를 지워도 계산이 달라지지 않게 FK를 걸지 않는다. 90일이 지나면 device_id를 비운다.
-- status: chat_message와 같다. IN_PROGRESS인 동안의 cost는 미리 잡아 둔 금액이다.
-- input_tokens: 캐시에서 읽거나 캐시에 쓴 토큰을 뺀 입력 / cost: 달러
CREATE TABLE IF NOT EXISTS chat_usage
(
    id                 BIGINT         NOT NULL AUTO_INCREMENT,
    message_id         BIGINT         NOT NULL,
    device_id          VARCHAR(36)    NULL,
    status             VARCHAR(20)    NOT NULL,
    model              VARCHAR(50)    NOT NULL,
    input_tokens       BIGINT         NOT NULL DEFAULT 0,
    output_tokens      BIGINT         NOT NULL DEFAULT 0,
    cache_read_tokens  BIGINT         NOT NULL DEFAULT 0,
    cache_write_tokens BIGINT         NOT NULL DEFAULT 0,
    cost               DECIMAL(12, 8) NOT NULL,
    created_at         DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_chat_usage_message UNIQUE (message_id),
    INDEX idx_chat_usage_device (device_id, created_at),
    INDEX idx_chat_usage_created (created_at, cost)
);

-- 90일이 지난 메시지를 지울 때 쓴다.
CREATE INDEX idx_chat_message_created ON chat_message (created_at);
