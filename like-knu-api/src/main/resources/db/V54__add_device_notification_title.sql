-- 키워드 알림의 제목에 기기마다 걸린 키워드를 넣기 위해 기기별 제목을 저장한다.
-- NULL이면 notification의 제목을 그대로 쓴다. 이 칸이 없으면 새 서버가 알림을 읽지 못하므로 배포 전에 실행한다.
ALTER TABLE device_notification
    ADD COLUMN title VARCHAR(100) NULL;
