-- 시내버스를 이름 대신 국토교통부(TAGO) 노선 ID와 정류장 ID로 맞춘다.
-- 정류장 코드는 TAGO 정류소 ID에서 앞의 도시 구분 문자 3자를 뺀 값이다. 같은 정류장이면 공주(GOB)와 세종(SJB)의 코드가 같다.

-- 첫 갱신이 경로를 새 버스로 다시 연결하므로, 이전 버전으로 되돌릴 때 쓸 기존 연결을 남긴다.
-- 이전 버전을 배포한 뒤 아래를 실행하면 실시간 버스가 다시 보인다. 새 버전이 안정되면 백업 표를 지운다.
--   DELETE br FROM bus_route br JOIN route r ON r.id = br.route_id WHERE r.departure_stop_code IS NOT NULL;
--   INSERT IGNORE INTO bus_route (bus_id, route_id) SELECT bus_id, route_id FROM bus_route_backup_v44;
CREATE TABLE bus_route_backup_v44 LIKE bus_route;
INSERT INTO bus_route_backup_v44 (bus_id, route_id) SELECT bus_id, route_id FROM bus_route;

ALTER TABLE route
    ADD COLUMN departure_stop_code VARCHAR(20)  NULL,
    ADD COLUMN arrival_stop_codes  VARCHAR(100) NULL,
    ADD COLUMN is_timetable        BIT          NOT NULL DEFAULT b'0';

ALTER TABLE city_bus
    MODIFY COLUMN bus_number        VARCHAR(30) NOT NULL,
    ADD COLUMN tago_city_code       INT         NULL,
    ADD COLUMN tago_route_id        VARCHAR(30) NULL,
    ADD COLUMN tago_stop_id         VARCHAR(30) NULL,
    ADD COLUMN arrival_collected_at DATETIME    NULL,
    ADD CONSTRAINT uk_city_bus_tago UNIQUE (tago_stop_id, tago_route_id);

-- 신관캠
UPDATE route SET departure_stop_code = '286066010', arrival_stop_codes = '286055008,286055009,286055120,286055149'
WHERE campus = 'SINGWAN' AND origin = '터미널' AND destination = '신관초';
UPDATE route SET departure_stop_code = '286066009', arrival_stop_codes = '286070004,286034017'
WHERE campus = 'SINGWAN' AND origin = '터미널' AND destination = '중동';
UPDATE route SET departure_stop_code = '286066010', arrival_stop_codes = '293001084,293064017,293001072'
WHERE campus = 'SINGWAN' AND origin = '터미널' AND destination = '세종';
UPDATE route SET departure_stop_code = '286066012', arrival_stop_codes = '286066009'
WHERE campus = 'SINGWAN' AND origin = '신관초' AND destination = '터미널';
UPDATE route SET departure_stop_code = '286034016', arrival_stop_codes = '286066010'
WHERE campus = 'SINGWAN' AND origin = '중동' AND destination = '터미널';

-- 천안캠
UPDATE route SET departure_stop_code = '285000973', arrival_stop_codes = '285002086'
WHERE campus = 'CHEONAN' AND origin = '공주대' AND destination = '두정역';
UPDATE route SET departure_stop_code = '285000973', arrival_stop_codes = '285010125,285000685,285000686,285010014'
WHERE campus = 'CHEONAN' AND origin = '공주대' AND destination = '터미널';
UPDATE route SET departure_stop_code = '285000973', arrival_stop_codes = '285000677,285000678'
WHERE campus = 'CHEONAN' AND origin = '공주대' AND destination = '천안역';
UPDATE route SET departure_stop_code = '285000978', arrival_stop_codes = '285000972'
WHERE campus = 'CHEONAN' AND origin = '두정역' AND destination = '공주대';
UPDATE route SET departure_stop_code = '285000678', arrival_stop_codes = '285000972'
WHERE campus = 'CHEONAN' AND origin = '천안역' AND destination = '공주대';

-- 천안 터미널과 조치원역은 버스의 기점이라 출발 전에는 도착 정보가 없다. 지자체 시간표로 갱신한다.
UPDATE route SET departure_stop_code = '285000687', arrival_stop_codes = '285000972', is_timetable = b'1'
WHERE campus = 'CHEONAN' AND origin = '터미널' AND destination = '공주대';
UPDATE route SET departure_stop_code = '293001084', arrival_stop_codes = '286066009', is_timetable = b'1'
WHERE campus = 'SINGWAN' AND origin = '세종' AND destination = '공주대';

-- 첫 갱신에 실패해도 기존 시간표가 남도록 지금 버스에 노선 ID를 붙인다.
UPDATE city_bus
SET tago_city_code = 34010,
    tago_stop_id   = 'CAB285000687',
    tago_route_id  = CASE bus_number
        WHEN '112' THEN 'CAB285000064'
        WHEN '113' THEN 'CAB285000066'
        WHEN '120' THEN 'CAB285000080'
        WHEN '122' THEN 'CAB285000082'
        WHEN '140' THEN 'CAB285000088'
        WHEN '143' THEN 'CAB285000091'
        WHEN '147' THEN 'CAB285000296'
        WHEN '151' THEN 'CAB285000095'
        WHEN '152' THEN 'CAB285000096'
    END
WHERE bus_stop = '고속터미널' AND is_realtime = b'0'
  AND bus_number IN ('112', '113', '120', '122', '140', '143', '147', '151', '152');
UPDATE city_bus SET tago_city_code = 34020, tago_stop_id = 'GOB293001084', tago_route_id = 'GOB286000084'
WHERE bus_stop = '조치원역' AND is_realtime = b'0' AND bus_number = '500';
UPDATE city_bus SET tago_city_code = 12, tago_stop_id = 'SJB293001084', tago_route_id = 'SJB293000102'
WHERE bus_stop = '조치원역' AND is_realtime = b'0' AND bus_number = '550';
