-- 어드민에서 확인하고 처리한 신고와 건의는 handled를 TRUE로 바꾼다. 이미 있던 것은 모두 처리하지 않은 것으로 시작한다.
ALTER TABLE lounge_report
    ADD COLUMN handled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE suggestion
    ADD COLUMN handled BOOLEAN NOT NULL DEFAULT FALSE;

-- nickname_blocked: 신고가 쌓이거나 어드민에서 초기화해 그 사람이 다시 쓰지 못하는 닉네임
ALTER TABLE tray_stacking_nickname_report
    ADD COLUMN handled          BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN nickname_blocked BOOLEAN NOT NULL DEFAULT FALSE;
