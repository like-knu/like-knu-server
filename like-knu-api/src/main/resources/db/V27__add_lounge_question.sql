-- '오늘의 질문' 목록. 행을 추가하거나 active를 바꾸면 배포 없이 바로 적용된다.
-- question_date가 있으면 그날에만, 없으면 day_type에 맞는 요일에 id 순서대로 돌아가며 노출한다.
CREATE TABLE IF NOT EXISTS lounge_question
(
    id            BIGINT                                            NOT NULL AUTO_INCREMENT,
    question      VARCHAR(60)                                       NOT NULL,
    day_type      ENUM ('MONDAY', 'MIDWEEK', 'FRIDAY', 'WEEKEND')   NULL,
    question_date DATE                                              NULL,
    active        BOOLEAN                                           NOT NULL DEFAULT TRUE,
    created_at    DATETIME                                          NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_question_question_date UNIQUE (question_date),
    CONSTRAINT chk_lounge_question_schedule CHECK ((day_type IS NULL) <> (question_date IS NULL))
);

INSERT INTO lounge_question (question, day_type)
VALUES ('수업 몇 분 전까지 자 봤어요?', 'MONDAY'),
       ('오늘 아침 알람 몇 개 맞췄어요?', 'MONDAY'),
       ('지금 내 체력은 배터리 몇 %?', 'MONDAY'),
       ('월요일 1교시 vs 금요일 마지막 교시?', 'MONDAY'),
       ('오늘 하루를 네 글자로 말한다면?', 'MONDAY'),
       ('지금 기분을 이모지로 표현한다면?', 'MONDAY'),
       ('매일 1교시 vs 하루에 몰아서 5연강?', 'MIDWEEK'),
       ('우리 과 사람만 아는 우리 과 특징은?', 'MIDWEEK'),
       ('학교 근처 나만 아는 맛집은?', 'MIDWEEK'),
       ('평생 라면 금지 vs 평생 탄산 금지?', 'MIDWEEK'),
       ('학식에 나왔으면 하는 메뉴는?', 'MIDWEEK'),
       ('알바하다가 제일 황당했던 일은?', 'MIDWEEK'),
       ('자취 vs 기숙사 vs 통학?', 'MIDWEEK'),
       ('내 MBTI가 티 나는 순간은?', 'MIDWEEK'),
       ('갑자기 100만 원이 생긴다면?', 'MIDWEEK'),
       ('평생 하나만 먹는다면, 치킨 vs 피자?', 'MIDWEEK'),
       ('팀플할 때 나는 어떤 역할?', 'MIDWEEK'),
       ('지금 가방에 들어 있는 의외의 물건은?', 'MIDWEEK'),
       ('과제는 미리 vs 마감 직전?', 'MIDWEEK'),
       ('솔직히 이해 안 되는 유행은?', 'MIDWEEK'),
       ('학교에 딱 하나만 새로 생긴다면?', 'MIDWEEK'),
       ('민트초코, 좋아요 vs 싫어요?', 'MIDWEEK'),
       ('편의점 꿀조합 하나만 알려주세요', 'MIDWEEK'),
       ('평생 여름 vs 평생 겨울?', 'MIDWEEK'),
       ('불금 vs 집콕?', 'FRIDAY'),
       ('이번 주에 제일 웃겼던 일은?', 'FRIDAY'),
       ('금요일 공강 vs 월요일 공강?', 'FRIDAY'),
       ('이번 주의 나에게 점수를 준다면?', 'FRIDAY'),
       ('주말에 딱 하나만 할 수 있다면?', 'FRIDAY'),
       ('이번 주를 한 단어로 표현한다면?', 'FRIDAY'),
       ('오늘 몇 시에 일어났어요?', 'WEEKEND'),
       ('지금 배달시킨다면 뭐 먹을래요?', 'WEEKEND'),
       ('최근에 찍은 사진은 뭐예요?', 'WEEKEND'),
       ('월요일이 휴강이라면 뭐 할래요?', 'WEEKEND'),
       ('정주행하기 좋은 작품 추천해 주세요', 'WEEKEND'),
       ('오늘 집 밖에 나갔어요?', 'WEEKEND'),
       ('야식 하나만 고른다면?', 'WEEKEND'),
       ('공주, 천안, 예산에서 놀러 가기 좋은 곳은?', 'WEEKEND');

-- 질문에 답한 글이면 질문 문구를 그대로 남긴다. 질문을 고치거나 내려도 이미 쓴 글에는 영향이 없다.
ALTER TABLE lounge_post
    ADD COLUMN question VARCHAR(60) NULL AFTER author_token;
