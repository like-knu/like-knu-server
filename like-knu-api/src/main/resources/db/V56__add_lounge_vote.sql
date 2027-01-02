-- 둘 중 하나를 고르는 질문의 선택지. 둘 다 있으면 투표로, 둘 다 NULL이면 글로 답한다.
-- 투표를 받는 날에는 선택지를 바꾸지 않는다. 이미 받은 표의 뜻이 달라진다.
ALTER TABLE lounge_question
    ADD COLUMN option_a VARCHAR(20) NULL AFTER question,
    ADD COLUMN option_b VARCHAR(20) NULL AFTER option_a,
    ADD CONSTRAINT chk_lounge_question_options CHECK ((option_a IS NULL) = (option_b IS NULL));

-- 한 기기가 하루에 한 표. 같은 질문이 몇 주 뒤 다시 나오므로 날짜로 구분한다.
-- campus: 처음 투표할 때의 캠퍼스로, 선택을 바꿔도 그대로 둔다.
CREATE TABLE IF NOT EXISTS lounge_vote
(
    id          BIGINT          NOT NULL AUTO_INCREMENT,
    question_id BIGINT          NOT NULL,
    vote_date   DATE            NOT NULL,
    device_id   VARCHAR(36)     NOT NULL,
    campus      VARCHAR(20)     NOT NULL,
    choice      ENUM ('A', 'B') NOT NULL,
    created_at  DATETIME        NOT NULL,
    updated_at  DATETIME        NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_vote_device_question_date UNIQUE (device_id, question_id, vote_date),
    CONSTRAINT fk_lounge_vote_device FOREIGN KEY (device_id) REFERENCES device (id)
        ON DELETE CASCADE ON UPDATE CASCADE,
    INDEX idx_lounge_vote_question_date (question_id, vote_date),
    INDEX idx_lounge_vote_date (vote_date)
);

-- 글을 쓸 때 투표에서 고른 선택지. 나중에 투표를 바꿔도 글에는 그대로 남는다.
ALTER TABLE lounge_post
    ADD COLUMN question_option VARCHAR(20) NULL AFTER question;

UPDATE lounge_question SET option_a = '월요일 1교시', option_b = '금요일 마지막 교시' WHERE question = '월요일 1교시 vs 금요일 마지막 교시?';
UPDATE lounge_question SET option_a = '매일 1교시', option_b = '몰아서 5연강' WHERE question = '매일 1교시 vs 하루에 몰아서 5연강?';
UPDATE lounge_question SET option_a = '미리', option_b = '마감 직전' WHERE question = '과제는 미리 vs 마감 직전?';
UPDATE lounge_question SET option_a = '금요일 공강', option_b = '월요일 공강' WHERE question = '금요일 공강 vs 월요일 공강?';

INSERT INTO lounge_question (question, option_a, option_b, day_type)
VALUES ('취업할 때 더 도움이 되는 건?', '높은 학점', '인턴 경험', 'MONDAY'),
       ('휴학, 한 번쯤 해보는 게 좋다?', '해보는 게 좋다', '안 해도 된다', 'MONDAY'),
       ('팀플에서 더 힘든 팀원은?', '연락 안 되는 팀원', '자기 말만 맞다는 팀원', 'MIDWEEK'),
       ('졸업 후 일하고 싶은 곳은?', '수도권', '수도권 밖', 'MIDWEEK'),
       ('연봉 높고 야근 많은 회사 vs 연봉 낮고 정시 퇴근하는 회사?', '높은 연봉, 잦은 야근', '낮은 연봉, 정시 퇴근', 'MIDWEEK'),
       ('전공을 고를 때 더 중요한 건?', '적성', '취업', 'MIDWEEK'),
       ('시험 기간에 공부가 더 잘되는 곳은?', '도서관', '카페', 'MIDWEEK'),
       ('친구가 과 CC를 한다면?', '응원한다', '말린다', 'FRIDAY'),
       ('제일 친한 친구와 같이 자취할 수 있다?', '할 수 있다', '할 수 없다', 'FRIDAY'),
       ('헤어진 연인과 친구로 지낼 수 있다?', '지낼 수 있다', '지낼 수 없다', 'WEEKEND'),
       ('방학이 한 달 더 길어진다면?', '여행 가기', '돈 모으기', 'WEEKEND'),
       ('친구가 내 험담을 한 걸 알게 된다면?', '직접 물어본다', '조용히 멀어진다', 'WEEKEND');
