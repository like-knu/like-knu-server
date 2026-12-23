-- 같은 푸시 토큰이 여러 기기에 남아 있으면 마지막으로 접속한 기기만 남기고 비운다.
UPDATE device d
    JOIN (SELECT id,
                 ROW_NUMBER() OVER (
                     PARTITION BY expo_push_token
                     ORDER BY COALESCE(last_visited_at, registered_at) DESC, registered_at DESC, id
                     ) AS recency
          FROM device
          WHERE expo_push_token IS NOT NULL
            AND expo_push_token <> '') ranked ON ranked.id = d.id
SET d.expo_push_token = NULL
WHERE ranked.recency > 1;
