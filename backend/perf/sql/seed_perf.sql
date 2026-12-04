-- 로컬 백엔드 성능 테스트용 대량 시드 SQL (멱등 실행)
-- 대상: 로컬 성능 테스트 전용 DB (remake_perf). 운영/공용 DB에서는 절대 실행하지 않는다.
-- 생성 규모:
--   - perf-user-001 ~ perf-user-150 (150명, PREMIUM, 온보딩 완료)
--   - 계정당 냉장고 재료 12개 (동시성 차감용 대용량 재료 포함) -> 총 1,800행
--   - 계정당 영수증 2건 + 품목 6건 + 수동 지출 4건 + 소비 로그 4건
--   - 계정당 레시피 3개 (재료 4개, 단계 2개) + 저장 레시피 2개
--   - 계정당 식단표 1개 + 오늘 슬롯 2개 + 장바구니 3개 + 알림 3개
--   - 공유 레시피 50개 (VISIBLE) + 이번 주 저장 기록(랭킹/TOP3 부하용)

BEGIN;

-- ---------------------------------------------------------------------------
-- 0. 안전장치: 운영/실제 사용자 DB 오적용 방지
-- ---------------------------------------------------------------------------
DO $$
DECLARE
	non_perf_users bigint;
BEGIN
	IF current_database() <> 'remake_perf' THEN
		RAISE EXCEPTION
			'perf seed refused: current database is %, expected remake_perf.',
			current_database();
	END IF;

	SELECT count(*) INTO non_perf_users
	FROM users
	WHERE provider_user_id IS NULL OR provider_user_id NOT LIKE 'perf-user-%';

	IF non_perf_users >= 30 THEN
		RAISE EXCEPTION
			'perf seed refused: % non-perf user(s) found. Run only on a disposable local perf DB.',
			non_perf_users;
	END IF;
END $$;

-- ---------------------------------------------------------------------------
-- 1. 기존 perf-user-* 데이터 정리 (멱등 재실행)
-- ---------------------------------------------------------------------------
DELETE FROM events WHERE app_version = 'perf-seed' OR session_id LIKE 'perf-%';

CREATE TEMP TABLE perf_users_old ON COMMIT DROP AS
SELECT id FROM users WHERE provider = 'KAKAO' AND provider_user_id LIKE 'perf-user-%';

DELETE FROM usage_logs WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM generation_quota_grants WHERE user_id IN (SELECT id FROM perf_users_old);

CREATE TEMP TABLE perf_recipes_old ON COMMIT DROP AS
SELECT id FROM recipes WHERE user_id IN (SELECT id FROM perf_users_old);

CREATE TEMP TABLE perf_shared_old ON COMMIT DROP AS
SELECT id FROM shared_recipes WHERE recipe_id IN (SELECT id FROM perf_recipes_old);

DELETE FROM shared_recipe_reports
WHERE reporter_id IN (SELECT id FROM perf_users_old)
   OR shared_recipe_id IN (SELECT id FROM perf_shared_old);

DELETE FROM saved_recipes
WHERE user_id IN (SELECT id FROM perf_users_old)
   OR recipe_id IN (SELECT id FROM perf_recipes_old)
   OR shared_recipe_id IN (SELECT id FROM perf_shared_old);

DELETE FROM shared_recipe_weekly_ranks
WHERE shared_recipe_id IN (SELECT id FROM perf_shared_old);

DELETE FROM shared_recipes WHERE id IN (SELECT id FROM perf_shared_old);
DELETE FROM cart_items WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM notifications WHERE user_id IN (SELECT id FROM perf_users_old);

DELETE FROM meal_plan_slots
WHERE meal_plan_id IN (SELECT id FROM meal_plans WHERE user_id IN (SELECT id FROM perf_users_old));
DELETE FROM meal_plans WHERE user_id IN (SELECT id FROM perf_users_old);

DELETE FROM ingredient_logs WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM manual_ingredient_expenses WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM ingredients WHERE user_id IN (SELECT id FROM perf_users_old);

DELETE FROM receipt_items
WHERE receipt_id IN (SELECT id FROM receipts WHERE user_id IN (SELECT id FROM perf_users_old));
DELETE FROM receipts WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM receipt_first_applications WHERE user_id IN (SELECT id FROM perf_users_old);

DELETE FROM recipe_steps WHERE recipe_id IN (SELECT id FROM perf_recipes_old);
DELETE FROM recipe_ingredients WHERE recipe_id IN (SELECT id FROM perf_recipes_old);
DELETE FROM recipes WHERE id IN (SELECT id FROM perf_recipes_old);

DELETE FROM subscription_payments
WHERE user_id IN (SELECT id FROM perf_users_old)
   OR subscription_id IN (SELECT id FROM subscriptions WHERE user_id IN (SELECT id FROM perf_users_old));
DELETE FROM subscriptions WHERE user_id IN (SELECT id FROM perf_users_old);

DELETE FROM user_excluded_ingredients WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM account_deletion_requests WHERE user_id IN (SELECT id FROM perf_users_old);
DELETE FROM users WHERE id IN (SELECT id FROM perf_users_old);

-- ---------------------------------------------------------------------------
-- 2. 150명의 성능 테스트 계정 생성
-- ---------------------------------------------------------------------------
INSERT INTO users (
	provider, provider_user_id, email, role, plan, household_size,
	onboarding_completed, recipe_supplement_enabled, notification_enabled,
	last_meal_purpose, created_at, updated_at, deleted_at
)
SELECT
	'KAKAO',
	'perf-user-' || lpad(g::text, 3, '0'),
	NULL,
	'USER',
	'PREMIUM',
	(g % 4) + 1,
	true,
	(g % 2 = 0),
	true,
	'BALANCED',
	CURRENT_DATE - ((g % 30) + 1) + TIME '09:00',
	CURRENT_DATE - 1 + TIME '12:00',
	NULL
FROM generate_series(1, 150) AS g;

CREATE TEMP TABLE perf_users ON COMMIT DROP AS
SELECT
	id,
	provider_user_id,
	substring(provider_user_id FROM 11)::int AS seq
FROM users
WHERE provider = 'KAKAO' AND provider_user_id LIKE 'perf-user-%';

-- ---------------------------------------------------------------------------
-- 3. 영수증 (계정당 2건 = 300건) + 품목 (계정당 6건 = 900건)
-- ---------------------------------------------------------------------------
INSERT INTO receipts (
	user_id, purchased_on, purchased_time, receipt_number, store_name, store_code, image_key, created_at
)
SELECT
	u.id,
	CURRENT_DATE - (r.idx * 5),
	TIME '18:30',
	'PERF-' || lpad(u.seq::text, 3, '0') || '-' || r.idx,
	CASE r.idx WHEN 1 THEN '성능이마트' ELSE '성능홈플러스' END,
	CASE r.idx WHEN 1 THEN 'EMART' ELSE 'HOMEPLUS' END,
	'perf/receipt-' || u.seq || '-' || r.idx || '.jpg',
	CURRENT_DATE - (r.idx * 5) + TIME '19:00'
FROM perf_users u
CROSS JOIN (VALUES (1), (2)) AS r(idx);

INSERT INTO receipt_items (receipt_id, category_id, name, amount, unit, price, storage, created_at)
SELECT
	rc.id,
	c.id,
	v.name,
	v.amount,
	v.unit,
	v.price,
	v.storage,
	rc.created_at
FROM receipts rc
JOIN perf_users u ON u.id = rc.user_id
CROSS JOIN (VALUES
	('VEGETABLE', '양파', 500::numeric, 'EA', 4500::bigint, 'PANTRY'),
	('DAIRY_EGG', '계란', 300::numeric, 'EA', 7800::bigint, 'FRIDGE'),
	('MEAT', '닭가슴살', 5000::numeric, 'G', 12900::bigint, 'FRIDGE')
) AS v(category_code, name, amount, unit, price, storage)
JOIN ingredient_categories c ON c.code = v.category_code;

-- ---------------------------------------------------------------------------
-- 4. 냉장고 재료 (영수증 6개 + 수동 6개 = 계정당 12개, 총 1,800개)
-- ---------------------------------------------------------------------------
INSERT INTO ingredients (
	user_id, category_id, receipt_item_id, name, storage, expiration_date,
	amount, initial_amount, unit, price, created_at, updated_at
)
SELECT
	rc.user_id,
	ri.category_id,
	ri.id,
	ri.name,
	ri.storage,
	CASE ri.name
		WHEN '양파' THEN CURRENT_DATE + 10
		WHEN '계란' THEN CURRENT_DATE + 7
		ELSE CURRENT_DATE + 3
	END,
	ri.amount,
	ri.amount,
	ri.unit,
	ri.price,
	rc.created_at,
	rc.created_at
FROM receipts rc
JOIN perf_users u ON u.id = rc.user_id
JOIN receipt_items ri ON ri.receipt_id = rc.id;

INSERT INTO ingredients (
	user_id, category_id, receipt_item_id, name, storage, expiration_date,
	amount, initial_amount, unit, price, created_at, updated_at
)
SELECT
	u.id,
	c.id,
	NULL,
	v.name,
	v.storage,
	CURRENT_DATE + v.days,
	v.amount,
	v.amount,
	v.unit,
	v.price,
	CURRENT_DATE - 2 + TIME '11:00',
	CURRENT_DATE - 2 + TIME '11:00'
FROM perf_users u
CROSS JOIN (VALUES
	('VEGETABLE', '대파', 'FRIDGE', 2, 100::numeric, 'BUNCH', 2500::bigint),
	('BEAN_TOFU', '두부', 'FRIDGE', -1, 10::numeric, 'EA', 1800::bigint),
	('GRAIN', '쌀', 'PANTRY', 40, 20::numeric, 'KG', 25000::bigint),
	('SEASONING', '간장', 'PANTRY', 90, 2000::numeric, 'ML', 3500::bigint),
	('PROCESSED', '만두', 'FREEZER', 20, 10::numeric, 'PACK', 4900::bigint),
	('VEGETABLE', '당근', 'FRIDGE', 1, 50::numeric, 'EA', 2200::bigint)
) AS v(category_code, name, storage, days, amount, unit, price)
JOIN ingredient_categories c ON c.code = v.category_code;

INSERT INTO manual_ingredient_expenses (
	ingredient_id, user_id, category_id, name, storage, amount, unit, price, created_at
)
SELECT i.id, i.user_id, i.category_id, i.name, i.storage, i.initial_amount, i.unit, i.price, i.created_at
FROM ingredients i
JOIN perf_users u ON u.id = i.user_id
WHERE i.receipt_item_id IS NULL;

INSERT INTO ingredient_logs (
	user_id, ingredient_id, type, name, amount, unit, cost_amount, created_at, category_id
)
SELECT
	u.id,
	NULL,
	'DISCARDED',
	'시금치',
	1,
	'BUNCH',
	1800,
	CURRENT_DATE - 3 + TIME '08:00',
	c.id
FROM perf_users u
JOIN ingredient_categories c ON c.code = 'VEGETABLE';

-- ---------------------------------------------------------------------------
-- 5. 레시피 (계정당 3개 = 450개) + 재료 + 단계 + 저장
-- ---------------------------------------------------------------------------
INSERT INTO recipes (user_id, source, title, servings, cook_minutes, tips, custom_options, created_at)
SELECT
	u.id,
	v.source,
	v.title || ' #' || u.seq,
	2,
	v.cook_minutes,
	'성능 테스트용 레시피입니다.',
	NULL,
	CURRENT_DATE - v.days_ago + TIME '12:00'
FROM perf_users u
CROSS JOIN (VALUES
	('QUICK', '성능 닭가슴살 덮밥', 20, 4),
	('CUSTOM', '성능 두부 된장찌개', 25, 2),
	('MEAL_PLAN', '성능 계란볶음밥', 15, 1)
) AS v(source, title, cook_minutes, days_ago);

INSERT INTO recipe_ingredients (
	recipe_id, ingredient_id, name, amount, unit, sort_order, created_at, category_code
)
SELECT
	r.id,
	NULL,
	v.name,
	v.amount,
	v.unit,
	v.sort_order,
	r.created_at,
	v.category_code
FROM recipes r
JOIN perf_users u ON u.id = r.user_id
CROSS JOIN (VALUES
	('닭가슴살', 100::numeric, 'G', 0, 'MEAT'),
	('양파', 1::numeric, 'EA', 1, 'VEGETABLE'),
	('계란', 2::numeric, 'EA', 2, 'DAIRY_EGG'),
	('간장', 15::numeric, 'ML', 3, 'SEASONING')
) AS v(name, amount, unit, sort_order, category_code);

INSERT INTO recipe_steps (recipe_id, step_no, content, created_at)
SELECT
	r.id,
	s.step_no,
	s.content,
	r.created_at
FROM recipes r
JOIN perf_users u ON u.id = r.user_id
CROSS JOIN (VALUES
	(1, '재료를 먹기 좋은 크기로 손질한다.'),
	(2, '팬에 넣고 중불에서 10분간 조리한다.')
) AS s(step_no, content);

-- 계정당 2개 저장 (FAVORITE / ALL 섞기)
INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, is_favorite, saved_at)
SELECT
	r.user_id,
	r.id,
	NULL,
	(r.source = 'QUICK'),
	r.created_at + INTERVAL '10 minutes'
FROM recipes r
JOIN perf_users u ON u.id = r.user_id
WHERE r.source IN ('QUICK', 'CUSTOM');

-- ---------------------------------------------------------------------------
-- 6. 식단표 (계정당 1개) + 슬롯 (계정당 2개) + 장바구니 (계정당 3개) + 알림 (계정당 3개)
-- ---------------------------------------------------------------------------
INSERT INTO meal_plans (
	user_id, start_date, purpose, meal_types, servings, generated_days, status, created_at, updated_at
)
SELECT
	u.id,
	CURRENT_DATE,
	'BALANCED',
	'BREAKFAST,DINNER',
	2,
	1,
	'COMPLETED',
	CURRENT_DATE - 1 + TIME '10:00',
	CURRENT_DATE - 1 + TIME '10:05'
FROM perf_users u;

INSERT INTO meal_plan_slots (
	meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at, updated_at
)
SELECT
	mp.id,
	CURRENT_DATE,
	CASE WHEN r.source = 'MEAL_PLAN' THEN 'BREAKFAST' ELSE 'DINNER' END,
	r.id,
	NULL,
	mp.created_at,
	mp.updated_at
FROM meal_plans mp
JOIN perf_users u ON u.id = mp.user_id
JOIN recipes r ON r.user_id = u.id AND r.source IN ('MEAL_PLAN', 'QUICK');

INSERT INTO cart_items (
	user_id, recipe_id, meal_plan_slot_id, category_id, name, amount, unit, created_at, updated_at
)
SELECT
	u.id,
	r.id,
	NULL,
	c.id,
	v.name,
	v.amount,
	v.unit,
	CURRENT_DATE - 1 + TIME '11:00',
	CURRENT_DATE - 1 + TIME '11:00'
FROM perf_users u
JOIN recipes r ON r.user_id = u.id AND r.source = 'CUSTOM'
CROSS JOIN (VALUES
	('VEGETABLE', '애호박', 2::numeric, 'EA'),
	('VEGETABLE', '버섯', 200::numeric, 'G'),
	('DAIRY_EGG', '우유', 500::numeric, 'ML')
) AS v(category_code, name, amount, unit)
JOIN ingredient_categories c ON c.code = v.category_code;

INSERT INTO notifications (
	user_id, type, ingredient_id, meal_plan_id, message, read_at, created_at
)
SELECT
	u.id,
	'EXPIRY_SOON',
	NULL,
	NULL,
	'임박한 재료가 있어요. 냉장고를 확인해 보세요. #' || n.idx,
	CASE WHEN n.idx = 1 THEN NULL ELSE CURRENT_DATE - 1 + TIME '12:00' END,
	CURRENT_DATE - (n.idx - 1) + TIME '08:00'
FROM perf_users u
CROSS JOIN (VALUES (1), (2), (3)) AS n(idx);

-- ---------------------------------------------------------------------------
-- 7. 공유 레시피 50개 + 이번 주 저장 기록 (랭킹/TOP3 부하용)
-- ---------------------------------------------------------------------------
INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
SELECT
	r.id,
	'성능 공유 레시피 #' || u.seq,
	'perf/shared-' || u.seq || '.jpg',
	'VISIBLE',
	date_trunc('week', CURRENT_TIMESTAMP) + INTERVAL '1 hour' * (u.seq % 24),
	date_trunc('week', CURRENT_TIMESTAMP) + INTERVAL '1 hour' * (u.seq % 24)
FROM perf_users u
JOIN recipes r ON r.user_id = u.id AND r.source = 'QUICK'
WHERE u.seq <= 50;

-- 51~100번 사용자가 상위 공유 레시피들을 저장해 이번 주 인기 랭킹 분포 형성
INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, is_favorite, saved_at)
SELECT
	saver.id,
	sr.recipe_id,
	sr.id,
	false,
	date_trunc('week', CURRENT_TIMESTAMP) + INTERVAL '2 hours'
FROM shared_recipes sr
JOIN recipes r ON r.id = sr.recipe_id
JOIN perf_users author ON author.id = r.user_id
JOIN perf_users saver ON saver.seq BETWEEN 51 AND (51 + (51 - author.seq) / 2)
WHERE author.seq <= 50
ON CONFLICT DO NOTHING;

COMMIT;
