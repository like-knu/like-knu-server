-- 챗봇이 읽은 공지 본문. 다시 읽으면 덮어쓴다.
-- title: 본문을 읽을 때의 공지 제목. 지금 제목과 다르면 다시 읽는다.
-- content: 본문 글자. 이미지나 첨부파일만 있는 공지는 빈 문자열
-- attachments: 첨부파일 이름. 줄바꿈으로 구분한다.
CREATE TABLE IF NOT EXISTS announcement_content
(
    announcement_id VARCHAR(60) NOT NULL,
    title           VARCHAR(100) NOT NULL,
    content         TEXT        NOT NULL,
    has_image       BOOLEAN     NOT NULL DEFAULT FALSE,
    attachments     TEXT        NULL,
    fetched_at      DATETIME    NOT NULL,
    PRIMARY KEY (announcement_id),
    CONSTRAINT fk_announcement_content_announcement FOREIGN KEY (announcement_id) REFERENCES announcement (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);
