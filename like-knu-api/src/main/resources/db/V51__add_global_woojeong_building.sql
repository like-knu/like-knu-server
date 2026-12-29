-- 캠퍼스 맵에 글로벌우정연수관(2025년 12월 준공)과 옮겨 온 사범대학 학과를 더한다.
-- 출처: 사범대학 학과 홈페이지 (2026-12-30 확인). 학교 캠퍼스맵에 아직 없어 좌표는 직접 확인했다.

START TRANSACTION;

INSERT INTO campus_place (campus, name, type, latitude, longitude, keywords)
VALUES ('SINGWAN', '글로벌우정연수관', 'BUILDING', 36.4717297, 127.1400746, '사대,사범대');

INSERT INTO campus_place_facility (place_id, floor, name, category, display_order)
SELECT p.id, n.floor, n.name, NULL, n.display_order
FROM (SELECT 5 AS floor, '경영·금융교육과(구 상업정보교육과) 학과사무실' AS name, 10 AS display_order
      UNION ALL SELECT 5, '경영·금융교육과(구 상업정보교육과) 교수연구실', 20
      UNION ALL SELECT 5, '일반사회교육과 학과사무실', 30
      UNION ALL SELECT 5, '일반사회교육과 교수연구실', 40
      UNION ALL SELECT 5, '윤리교육과 교수연구실', 50
      UNION ALL SELECT 4, '교육학과 학과사무실', 10
      UNION ALL SELECT 4, '교육학과 교수연구실', 20
      UNION ALL SELECT 4, '영어교육과 학과사무실', 30
      UNION ALL SELECT 4, '영어교육과 교수연구실', 40
      UNION ALL SELECT 4, '윤리교육과 학과사무실', 50) n
         JOIN campus_place p ON p.campus = 'SINGWAN' AND p.name = '글로벌우정연수관';

COMMIT;
