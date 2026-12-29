-- 캠퍼스 맵에서 옮긴 학과의 사무실·연구실 위치를 고치고 빠진 시설을 더한다.
-- 출처: 사범대학·자연과학대학·간호보건대학·의류상품학과 홈페이지, 장애학생지원센터 안내, 소비조합 구내식당 안내 (2026-12-30 확인)

START TRANSACTION;

-- 지금 건물에 없는 사무실과 연구실을 숨긴다.
-- 영어교육과·교육학과·윤리교육과·경영·금융교육과·일반사회교육과는 글로벌우정연수관으로 옮겼다.
-- 글로벌우정연수관은 V51에서 새 장소로 추가한다.
UPDATE campus_place_facility f
    JOIN campus_place p ON p.id = f.place_id
SET f.active = FALSE
WHERE p.campus = 'SINGWAN'
  AND (p.name, f.floor, f.name) IN (
    ('사범1관', 1, '영어교육과 학과사무실'),
    ('사범1관', 1, '체육교육과 교수연구실'),
    ('사범1관', 2, '교육학과'),
    ('사범1관', 2, '윤리교육과'),
    ('사범2관', 6, '일반사회교육과 학과사무실'),
    ('사범2관', 6, '일반사회교육과 교수연구실'),
    ('사범2관', 2, '의류상품학과 학과사무실'),
    ('교육정보관', 1, '국어교육과 교수연구실'),
    ('교육정보관', 1, '영어교육과 교수연구실'),
    ('외국어상업정보관', 2, '경영·금융교육과(구 상업정보교육과) 학과사무실'),
    ('외국어상업정보관', 2, '경영·금융교육과(구 상업정보교육과) 교수연구실'),
    ('외국어상업정보관', 1, '영어교육과 교수연구실'));

INSERT INTO campus_place_facility (place_id, floor, name, category, display_order)
SELECT p.id, n.floor, n.name, n.category, n.display_order
FROM (SELECT '사범대학관' AS place, 5 AS floor, '국어교육과 교수연구실' AS name, NULL AS category, 30 AS display_order
      UNION ALL SELECT '사범대학관', 5, '한문교육과 교수연구실', NULL, 40
      UNION ALL SELECT '사범대학관', 4, '국어교육과 교수연구실', NULL, 10
      UNION ALL SELECT '사범대학관', 4, '한문교육과 교수연구실', NULL, 20
      UNION ALL SELECT '사범대학관', 3, '한문교육과 교수연구실', NULL, 30
      UNION ALL SELECT '문화체육관', 2, '체육교육과 학과사무실', NULL, 10
      UNION ALL SELECT '문화체육관', 2, '체육교육과 교수연구실', NULL, 20
      UNION ALL SELECT '생활미술관', 1, '기술·가정교육과 학과사무실', NULL, 40
      UNION ALL SELECT '간호보건대학·예술대학관', 4, '스터디카페 휴(休)', NULL, 40
      UNION ALL SELECT '간호보건대학·예술대학관', 3, '의류상품학과 사무실', NULL, 40
      UNION ALL SELECT '간호보건대학·예술대학관', 3, '학생휴게실', NULL, 50
      UNION ALL SELECT '간호보건대학·예술대학관', -1, '강당', NULL, 10
      UNION ALL SELECT '웅비학생회관', 1, '장애학생지원센터', NULL, 40
      UNION ALL SELECT '학생복지관', 1, '늘솜식당', 'CAFETERIA', 10
      UNION ALL SELECT '학생복지관', 1, '소담식당', 'CAFETERIA', 20) n
         JOIN campus_place p ON p.campus = 'SINGWAN' AND p.name = n.place;

-- 시간표에 적히는 건물 약칭으로도 찾을 수 있게 한다.
UPDATE campus_place
SET keywords = CASE name
                   WHEN '특수문헌정보관' THEN '특문'
                   WHEN '교육정보관' THEN '교정'
                   WHEN '간호보건대학·예술대학관' THEN '간호대,예대,예술대,간호보건예술'
    END
WHERE campus = 'SINGWAN'
  AND name IN ('특수문헌정보관', '교육정보관', '간호보건대학·예술대학관');

COMMIT;
