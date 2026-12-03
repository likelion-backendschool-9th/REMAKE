-- P1-3 (B5): 핵심 쿼리 EXPLAIN (ANALYZE, BUFFERS) 일괄 검증 스크립트
-- 실행 전 ANALYZE로 통계를 최신화하고 주요 조회 쿼리의 인덱스 사용 여부와 실행 시간을 확인한다.

ANALYZE;

\echo '=== 1. 냉장고 재료 목록 (만료 임박순) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT i.id, i.name, i.storage, i.expiration_date, i.amount, i.unit
FROM ingredients i
WHERE i.user_id = (SELECT id FROM users WHERE provider_user_id = 'perf-user-001')
ORDER BY i.expiration_date ASC, i.id ASC;

\echo '=== 2. 영수증 월별 목록 ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT r.id, r.store_name, r.purchased_on
FROM receipts r
WHERE r.user_id = (SELECT id FROM users WHERE provider_user_id = 'perf-user-001')
  AND r.purchased_on >= date_trunc('month', CURRENT_DATE)::date
  AND r.purchased_on < (date_trunc('month', CURRENT_DATE) + INTERVAL '1 month')::date
ORDER BY r.purchased_on DESC, r.id DESC;

\echo '=== 3. 저장 레시피 목록 (최신 저장순) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT sr.id, sr.recipe_id, sr.is_favorite, sr.saved_at
FROM saved_recipes sr
WHERE sr.user_id = (SELECT id FROM users WHERE provider_user_id = 'perf-user-001')
ORDER BY sr.saved_at DESC, sr.id DESC
LIMIT 20 OFFSET 0;

\echo '=== 4. 알림 목록 (최신순 페이징) ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT n.id, n.type, n.message, n.read_at, n.created_at
FROM notifications n
WHERE n.user_id = (SELECT id FROM users WHERE provider_user_id = 'perf-user-001')
ORDER BY n.created_at DESC, n.id DESC
LIMIT 20 OFFSET 0;

\echo '=== 5. 공유 레시피 최신순 목록 ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT s.id, s.recipe_id, s.title, s.created_at
FROM shared_recipes s
WHERE s.status = 'VISIBLE'
ORDER BY s.created_at DESC, s.id DESC
LIMIT 20 OFFSET 0;

\echo '=== 6. 이번 주 공유 레시피 인기 랭킹 집계 ==='
EXPLAIN (ANALYZE, BUFFERS)
SELECT s.id, COUNT(sv.id) AS save_count
FROM shared_recipes s
JOIN saved_recipes sv ON sv.shared_recipe_id = s.id
WHERE s.status = 'VISIBLE'
  AND sv.saved_at >= date_trunc('week', CURRENT_TIMESTAMP)
GROUP BY s.id
ORDER BY save_count DESC, s.created_at DESC
LIMIT 20;
