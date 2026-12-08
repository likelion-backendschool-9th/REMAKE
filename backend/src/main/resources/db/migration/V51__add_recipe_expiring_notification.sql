-- #683: 저장하지 않은 레시피 만료 전날 알림(RECIPE_EXPIRING).
-- 회원·하루 1건(묶음). 배치 재실행 중복은 유니크 인덱스로 막는다.

ALTER TABLE notifications DROP CONSTRAINT ck_notifications_type;
ALTER TABLE notifications ADD CONSTRAINT ck_notifications_type CHECK (type IN (
    'EXPIRY_SOON', 'EXPIRED', 'MEAL_PLAN_COMPLETED', 'MEAL_PLAN_FAILED', 'RECIPE_EXPIRING'
));

CREATE UNIQUE INDEX uk_notifications_recipe_expiring_daily
    ON notifications (user_id, ((created_at)::date))
    WHERE type = 'RECIPE_EXPIRING';
