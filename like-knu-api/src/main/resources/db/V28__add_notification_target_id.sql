-- 알림이 가리키는 대상의 ID. 대상의 종류는 type으로 구분한다. (KEYWORD_MATCH: 공지사항)
ALTER TABLE notification
    ADD COLUMN target_id VARCHAR(60) NULL;

-- 이미 발송한 키워드 알림은 URL이 같은 공지사항을 찾아 채운다.
UPDATE notification n
    JOIN announcement a ON a.announcement_url = n.notification_url
SET n.target_id = a.id
WHERE n.type = 'KEYWORD_MATCH'
  AND n.target_id IS NULL;
