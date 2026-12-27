-- reviewed: 운영자가 어드민에서 읽고 확인한 답변. 새 서버를 배포하기 전에 적용한다.
ALTER TABLE chat_message
    ADD COLUMN reviewed BOOLEAN NOT NULL DEFAULT FALSE;
