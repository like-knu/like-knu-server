-- 챗봇이 읽은 공지 첨부파일의 글자. 다시 읽으면 덮어쓴다.
-- title: 첨부파일을 읽을 때의 공지 제목. 지금 제목과 다르면 다시 읽는다.
-- content: 읽은 파일의 이름과 글자. 읽은 파일이 없으면 빈 문자열
-- unread_names: 읽지 못한 파일 이름. 줄바꿈으로 구분한다.
CREATE TABLE IF NOT EXISTS announcement_attachment_content
(
    announcement_id VARCHAR(60)  NOT NULL,
    title           VARCHAR(100) NOT NULL,
    content         MEDIUMTEXT   NOT NULL,
    unread_names    TEXT         NULL,
    fetched_at      DATETIME     NOT NULL,
    PRIMARY KEY (announcement_id),
    CONSTRAINT fk_announcement_attachment_content_announcement FOREIGN KEY (announcement_id) REFERENCES announcement (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);
