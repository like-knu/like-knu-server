-- 어드민에서 시내버스 시간표를 고치기 전의 시간표. 되돌리면 그 행을 지운다.
-- timetable: 한 줄에 버스 하나씩 '번호<탭>08:30 09:00' 형태로 적는다.
CREATE TABLE IF NOT EXISTS city_bus_timetable_history
(
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    route_id   VARCHAR(60) NOT NULL,
    timetable  TEXT        NOT NULL,
    created_at DATETIME    NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_city_bus_timetable_history_route_id (route_id)
);
