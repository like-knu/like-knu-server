-- 적용 전 중복 행이 없어야 한다. 아래 쿼리의 결과가 있으면 먼저 정리한다.
-- menu 행을 삭제하면 연결된 menu_rating(별점)도 함께 삭제되므로 남길 행을 확인하고 삭제한다.
--
-- SELECT cafeteria_id, menu_date, meal_type, COUNT(*) AS cnt, GROUP_CONCAT(id) AS ids
-- FROM menu
-- GROUP BY cafeteria_id, menu_date, meal_type
-- HAVING COUNT(*) > 1;

ALTER TABLE menu
    ADD UNIQUE INDEX cafeteria_date_meal_uix (cafeteria_id, menu_date, meal_type);
