-- 라운지 금칙어/홍보 링크 규칙. 수정하면 서버 재시작 없이 다음 글 작성부터 적용된다.
-- type
--   TEXT    : 원문에서 찾아 차단 (기본값)
--   COMPACT : 공백을 지우고 찾아 차단. '동창 녀석' → '동창녀석'처럼 단어 경계에서 오탐될 수 있으니 주의
--   ALLOW   : 금칙어를 포함하지만 정상적인 표현
--   LINK    : 홍보성 링크 차단
-- '씨발'은 예외가 많아 LoungeContentValidator의 정규식으로 검사한다.
-- 한 글자 규칙은 오탐 위험이 커서 이미 검토한 단어만 허용한다.
CREATE TABLE IF NOT EXISTS lounge_filter_rule
(
    id         BIGINT                                                 NOT NULL AUTO_INCREMENT,
    pattern    VARCHAR(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    type       ENUM ('TEXT', 'COMPACT', 'ALLOW', 'LINK')              NOT NULL DEFAULT 'TEXT',
    active     BOOLEAN                                                NOT NULL DEFAULT TRUE,
    created_at DATETIME                                               NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_filter_rule_type_pattern UNIQUE (type, pattern),
    CONSTRAINT ck_lounge_filter_rule_pattern CHECK (CHAR_LENGTH(TRIM(pattern)) >= 2 OR pattern IN ('좆', '썅'))
);

INSERT INTO lounge_filter_rule (pattern, type)
VALUES ('시발', 'TEXT'),
       ('병신', 'TEXT'),
       ('지랄', 'TEXT'),
       ('썅', 'TEXT'),
       ('창녀', 'TEXT'),
       ('ㅆㅂ', 'COMPACT'),
       ('ㅅㅂ', 'COMPACT'),
       ('ㅂㅅ', 'COMPACT'),
       ('ㅈㄹ', 'COMPACT'),
       ('개새끼', 'COMPACT'),
       ('미친놈', 'COMPACT'),
       ('미친년', 'COMPACT'),
       ('좆', 'COMPACT'),
       ('느금마', 'COMPACT'),
       ('바카라', 'COMPACT'),
       ('카지노', 'COMPACT'),
       ('시발점', 'ALLOW'),
       ('시발역', 'ALLOW'),
       ('시발택시', 'ALLOW'),
       ('시발표', 'ALLOW'),
       ('질병', 'ALLOW'),
       ('open.kakao.com', 'LINK'),
       ('t.me/', 'LINK'),
       ('telegram.me/', 'LINK'),
       ('bit.ly/', 'LINK'),
       ('tinyurl.com/', 'LINK');
