-- 챗봇 대화. 마지막 사용 후 90일이 지나면 삭제한다.
-- deleted: 학생이 지운 대화. 앱에는 보여 주지 않고, 보관 기간이 지나면 함께 삭제한다.
CREATE TABLE IF NOT EXISTS chat_conversation
(
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    public_id    VARCHAR(36) NOT NULL,
    device_id    VARCHAR(36) NOT NULL,
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_used_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted      BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT uk_chat_conversation_public_id UNIQUE (public_id),
    CONSTRAINT fk_chat_conversation_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    INDEX idx_chat_conversation_last_used (last_used_at)
);

-- 질문과 답변. role: USER, ASSISTANT / status: IN_PROGRESS, COMPLETED, STOPPED, FAILED
-- sources: 답변에 사용한 앱 화면 정보(JSON 배열). 답변에만 있다.
-- feedback: 학생의 평가. GOOD, BAD. 평가하지 않았으면 NULL
CREATE TABLE IF NOT EXISTS chat_message
(
    id              BIGINT      NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT      NOT NULL,
    role            VARCHAR(20) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    content         TEXT        NOT NULL,
    sources         TEXT        NULL,
    feedback        VARCHAR(10) NULL,
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_chat_message_conversation FOREIGN KEY (conversation_id) REFERENCES chat_conversation (id)
        ON DELETE CASCADE
);
