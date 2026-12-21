-- 월별 학사일정 조회(/api/v2/schedules)용 인덱스
-- 기간 겹침 조건(start_date <= :end AND end_date >= :start)은 end_date 범위로 좁힌 뒤 start_date를 인덱스 안에서 거른다.
-- 지난 일정은 계속 쌓이고 조회는 주로 최근 달이므로 end_date를 선두 컬럼으로 둔다.
-- MAX(end_date) 조회도 이 인덱스를 쓴다.
ALTER TABLE academic_calendar
    ADD INDEX academic_calendar_end_start_idx (end_date, start_date);
