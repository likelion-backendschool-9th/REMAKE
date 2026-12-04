-- #564: 삭제 이력은 보존하되 같은 주 새 공유를 막지 않는다.
-- 공개/숨김 글의 중복은 계속 DB에서 막아 동시 게시도 한 건만 허용한다.
-- 인덱스 교체는 Flyway 트랜잭션 안에서 처리하며 기존 전체 유일성보다 완화되는 변경이다.
DROP INDEX uk_shared_recipes_recipe_week;
CREATE UNIQUE INDEX uk_shared_recipes_recipe_week
    ON shared_recipes (recipe_id, date_trunc('week', created_at))
    WHERE status IN ('VISIBLE', 'HIDDEN');
