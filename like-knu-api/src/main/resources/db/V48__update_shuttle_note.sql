-- 셔틀버스 노선 안내문을 자연스러운 표현으로 고친다.
UPDATE shuttle
SET note = '매주 월요일에만 운행해요.'
WHERE id = 'shuttle_ea5138f6d96d4b5c898938e8b69e18aa'; -- 대전 → 예산캠

UPDATE shuttle
SET note = '두정역과 천안시외버스터미널에서 자리가 다 차면 천안여고에서는 탈 수 없어요.'
WHERE id = 'shuttle_81db4dfc14224566b8a35568bdf4fb0e'; -- 천안 → 신관캠
