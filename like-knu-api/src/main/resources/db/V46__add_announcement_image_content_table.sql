-- AI가 공지 이미지에서 옮긴 글자. 다시 읽으면 덮어쓴다.
-- title: 이미지를 읽을 때의 공지 제목. 지금 제목과 다르면 다시 읽는다.
-- content: 이미지에서 옮긴 글자. 글자를 찾지 못했으면 빈 문자열
-- unread_count: 읽지 못한 이미지 수
CREATE TABLE IF NOT EXISTS announcement_image_content
(
    announcement_id VARCHAR(60)  NOT NULL,
    title           VARCHAR(100) NOT NULL,
    content         MEDIUMTEXT   NOT NULL,
    unread_count    INT          NOT NULL,
    fetched_at      DATETIME     NOT NULL,
    PRIMARY KEY (announcement_id),
    CONSTRAINT fk_announcement_image_content_announcement FOREIGN KEY (announcement_id) REFERENCES announcement (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);
