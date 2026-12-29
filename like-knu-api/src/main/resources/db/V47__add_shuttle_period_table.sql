-- 셔틀버스를 운행하는 기간. 학기마다 학교 공지를 보고 한 줄씩 추가한다.
-- name: 앱에 보여 줄 학기 이름
CREATE TABLE IF NOT EXISTS shuttle_period
(
    shuttle_type ENUM ('SCHOOL_BUS', 'CIRCULAR_BUS') NOT NULL,
    start_date   DATE                                NOT NULL,
    end_date     DATE                                NOT NULL,
    name         VARCHAR(20)                         NOT NULL,
    PRIMARY KEY (shuttle_type, start_date)
);

INSERT INTO shuttle_period (shuttle_type, start_date, end_date, name)
VALUES ('SCHOOL_BUS', '2026-09-01', '2026-12-18', '2학기'),
       ('CIRCULAR_BUS', '2026-09-01', '2026-12-18', '2학기');
