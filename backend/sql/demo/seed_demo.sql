-- Demo accounts, domain rows, and is_seed=true events (#187 / WBS 8.5).
-- NOT a Flyway migration. Run only on local/demo DBs via run_demo_seed.sh.
-- Idempotent: deletes prior demo-seed-* users and this script's events (app_version/session), then re-inserts.
-- Does not delete other is_seed rows (e.g. usability-test account seeds from #376).
-- Does not touch Flyway reference data (ingredient_categories / ingredient_catalog, #60).
--
-- Login (local, remake.oauth.mock-enabled=true):
--   POST /api/v1/public/auth/oauth/kakao  { "code": "<provider_user_id>", "redirectUri": "http://localhost:3000" }
--   codes: demo-seed-main | demo-seed-peer | demo-seed-admin | demo-seed-new

BEGIN;

-- Refuse accidental apply on a populated (likely non-demo) database.
-- Shell sets demo_seed.confirmed=1 when DEMO_SEED_CONFIRM_DB matches host:port/name.
DO $$
DECLARE
	non_demo_users bigint;
	real_social bigint;
	test_users bigint;
	confirmed text := coalesce(current_setting('demo_seed.confirmed', true), '');
BEGIN
	SELECT count(*) INTO test_users
	FROM users
	WHERE provider = 'TEST';
	IF test_users > 0 THEN
		RAISE EXCEPTION
			'demo seed refused: % TEST provider user(s) present (usability-test accounts). Use a disposable DB.',
			test_users;
	END IF;

	SELECT count(*) INTO non_demo_users
	FROM users
	WHERE provider_user_id IS NULL OR provider_user_id NOT LIKE 'demo-seed-%';
	IF non_demo_users >= 30 THEN
		RAISE EXCEPTION
			'demo seed refused: % non-demo users (likely not a local/demo DB). Use a disposable DB.',
			non_demo_users;
	END IF;

	-- Catches SSH-tunnel-to-localhost and early prod (under 30 users).
	SELECT count(*) INTO real_social
	FROM users
	WHERE deleted_at IS NULL
	  AND provider IN ('KAKAO', 'NAVER', 'GOOGLE')
	  AND (provider_user_id IS NULL OR provider_user_id NOT LIKE 'demo-seed-%');
	IF real_social > 0 AND confirmed <> '1' THEN
		RAISE EXCEPTION
			'demo seed refused: % active non-demo social user(s). Set DEMO_SEED_CONFIRM_DB=host:port/dbname and re-run.',
			real_social;
	END IF;
END $$;

-- ---------------------------------------------------------------------------
-- 0. Cleanup previous demo rows
-- ---------------------------------------------------------------------------
DELETE FROM events WHERE app_version = 'demo-seed' OR session_id LIKE 'demo-seed-%';

CREATE TEMP TABLE demo_users_old ON COMMIT DROP AS
SELECT id FROM users WHERE provider = 'KAKAO' AND provider_user_id LIKE 'demo-seed-%';

DELETE FROM usage_logs WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM generation_quota_grants WHERE user_id IN (SELECT id FROM demo_users_old);

CREATE TEMP TABLE demo_recipes_old ON COMMIT DROP AS
SELECT id FROM recipes WHERE user_id IN (SELECT id FROM demo_users_old);

CREATE TEMP TABLE demo_shared_old ON COMMIT DROP AS
SELECT id FROM shared_recipes WHERE recipe_id IN (SELECT id FROM demo_recipes_old);

DELETE FROM shared_recipe_reports
WHERE reporter_id IN (SELECT id FROM demo_users_old)
   OR shared_recipe_id IN (SELECT id FROM demo_shared_old);

DELETE FROM saved_recipes
WHERE user_id IN (SELECT id FROM demo_users_old)
   OR recipe_id IN (SELECT id FROM demo_recipes_old)
   OR shared_recipe_id IN (SELECT id FROM demo_shared_old);

DELETE FROM shared_recipe_weekly_ranks
WHERE shared_recipe_id IN (SELECT id FROM demo_shared_old);

DELETE FROM shared_recipes WHERE id IN (SELECT id FROM demo_shared_old);

DELETE FROM cart_items WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM notifications WHERE user_id IN (SELECT id FROM demo_users_old);

DELETE FROM meal_plan_slots
WHERE meal_plan_id IN (SELECT id FROM meal_plans WHERE user_id IN (SELECT id FROM demo_users_old));
DELETE FROM meal_plans WHERE user_id IN (SELECT id FROM demo_users_old);

DELETE FROM ingredient_logs WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM manual_ingredient_expenses WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM ingredients WHERE user_id IN (SELECT id FROM demo_users_old);

DELETE FROM receipt_items
WHERE receipt_id IN (SELECT id FROM receipts WHERE user_id IN (SELECT id FROM demo_users_old));
DELETE FROM receipts WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM receipt_first_applications WHERE user_id IN (SELECT id FROM demo_users_old);

DELETE FROM recipe_steps WHERE recipe_id IN (SELECT id FROM demo_recipes_old);
DELETE FROM recipe_ingredients WHERE recipe_id IN (SELECT id FROM demo_recipes_old);
DELETE FROM recipes WHERE id IN (SELECT id FROM demo_recipes_old);

DELETE FROM subscription_payments
WHERE user_id IN (SELECT id FROM demo_users_old)
   OR subscription_id IN (SELECT id FROM subscriptions WHERE user_id IN (SELECT id FROM demo_users_old));
DELETE FROM subscriptions WHERE user_id IN (SELECT id FROM demo_users_old);

DELETE FROM user_excluded_ingredients WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM account_deletion_requests WHERE user_id IN (SELECT id FROM demo_users_old);
DELETE FROM users WHERE id IN (SELECT id FROM demo_users_old);

-- Demo-owned settlement weeks only (relative to today). Safe on local/demo DBs.
DELETE FROM shared_recipe_weekly_settlements
WHERE week_start = (date_trunc('week', CURRENT_DATE)::date - 14);

-- ---------------------------------------------------------------------------
-- 1. Accounts
-- ---------------------------------------------------------------------------
-- main/peer created before W-2 content (week_start - 15). Recent signup metrics use demo-seed-new.
INSERT INTO users (
	provider, provider_user_id, email, role, plan, household_size,
	onboarding_completed, recipe_supplement_enabled, notification_enabled,
	last_meal_purpose, created_at, updated_at, deleted_at
) VALUES
	('KAKAO', 'demo-seed-main', NULL, 'USER', 'BASIC', 2,
	 true, true, true, 'BALANCED',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '09:00', CURRENT_DATE - 1 + TIME '12:00', NULL),
	('KAKAO', 'demo-seed-peer', NULL, 'USER', 'BASIC', 1,
	 true, false, true, 'SIMPLE',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '10:00', CURRENT_DATE - 2 + TIME '11:00', NULL),
	('KAKAO', 'demo-seed-admin', NULL, 'ADMIN', 'BASIC', 1,
	 true, false, true, NULL,
	 CURRENT_DATE - 30 + TIME '08:00', CURRENT_DATE - 5 + TIME '08:00', NULL),
	('KAKAO', 'demo-seed-new', NULL, 'USER', 'BASIC', 1,
	 true, true, true, 'BALANCED',
	 CURRENT_DATE - 6 + TIME '09:00', CURRENT_DATE - 6 + TIME '09:10', NULL);

CREATE TEMP TABLE demo_ids ON COMMIT DROP AS
SELECT
	(SELECT id FROM users WHERE provider_user_id = 'demo-seed-main') AS main_id,
	(SELECT id FROM users WHERE provider_user_id = 'demo-seed-peer') AS peer_id,
	(SELECT id FROM users WHERE provider_user_id = 'demo-seed-admin') AS admin_id,
	(SELECT id FROM users WHERE provider_user_id = 'demo-seed-new') AS new_id;

INSERT INTO user_excluded_ingredients (user_id, allergen_code)
SELECT main_id, code
FROM demo_ids
CROSS JOIN (VALUES ('PEANUT'), ('SHELLFISH')) AS a(code);

-- ---------------------------------------------------------------------------
-- 2. Fridge, receipt, manual expense, logs
-- ---------------------------------------------------------------------------
INSERT INTO receipts (
	user_id, purchased_on, purchased_time, receipt_number, store_name, store_code, image_key, created_at
)
SELECT main_id, CURRENT_DATE - 3, TIME '18:42', 'DEMO-RCPT-001', '데모마트', 'EMART',
       'demo/seed/receipt-001.jpg', CURRENT_DATE - 3 + TIME '19:05'
FROM demo_ids;

INSERT INTO receipt_first_applications (
	user_id, store_name, purchased_on, receipt_number, purchased_time, created_at
)
SELECT main_id, '데모마트', CURRENT_DATE - 3, 'DEMO-RCPT-001', TIME '18:42',
       CURRENT_DATE - 3 + TIME '19:05'
FROM demo_ids;

INSERT INTO receipt_items (receipt_id, category_id, name, amount, unit, price, storage, created_at)
SELECT r.id, c.id, v.name, v.amount, v.unit, v.price, v.storage, CURRENT_DATE - 3 + TIME '19:05'
FROM receipts r
JOIN demo_ids d ON d.main_id = r.user_id
CROSS JOIN (VALUES
	('VEGETABLE', '양파', 2::numeric, 'EA', 1500::bigint, 'PANTRY'),
	('DAIRY_EGG', '계란', 10::numeric, 'EA', 4500::bigint, 'FRIDGE'),
	('MEAT', '닭가슴살', 500::numeric, 'G', 6200::bigint, 'FRIDGE')
) AS v(category_code, name, amount, unit, price, storage)
JOIN ingredient_categories c ON c.code = v.category_code
WHERE r.receipt_number = 'DEMO-RCPT-001';

-- Fridge rows: some from receipt, some manual; mix of danger/soon/ok expirations
INSERT INTO ingredients (
	user_id, category_id, receipt_item_id, name, storage, expiration_date,
	amount, initial_amount, unit, price, created_at, updated_at
)
SELECT d.main_id, c.id, ri.id, ri.name, ri.storage,
       CASE ri.name
           WHEN '양파' THEN CURRENT_DATE
           WHEN '계란' THEN CURRENT_DATE + 5
           ELSE CURRENT_DATE + 2
       END,
       ri.amount, ri.amount, ri.unit, ri.price,
       CURRENT_DATE - 3 + TIME '19:05', CURRENT_DATE - 3 + TIME '19:05'
FROM demo_ids d
JOIN receipts r ON r.user_id = d.main_id AND r.receipt_number = 'DEMO-RCPT-001'
JOIN receipt_items ri ON ri.receipt_id = r.id
JOIN ingredient_categories c ON c.id = ri.category_id;

-- Manual rows: tofu expired (danger), green onion soon, pantry/freezer ok → danger 2 / soon 2 / ok 4 with receipt rows
INSERT INTO ingredients (
	user_id, category_id, receipt_item_id, name, storage, expiration_date,
	amount, initial_amount, unit, price, created_at, updated_at
)
SELECT d.main_id, c.id, NULL, v.name, v.storage, CURRENT_DATE + v.days,
       v.amount, v.amount, v.unit, v.price,
       CURRENT_DATE - 2 + TIME '11:00', CURRENT_DATE - 2 + TIME '11:00'
FROM demo_ids d
CROSS JOIN (VALUES
	('VEGETABLE', '대파', 'FRIDGE', 2, 1::numeric, 'BUNCH', 1200::bigint),
	('BEAN_TOFU', '두부', 'FRIDGE', -1, 1::numeric, 'EA', 1800::bigint),
	('GRAIN', '쌀', 'PANTRY', 40, 2::numeric, 'KG', 25000::bigint),
	('SEASONING', '간장', 'PANTRY', 90, 500::numeric, 'ML', 3500::bigint),
	('PROCESSED', '만두', 'FREEZER', 20, 1::numeric, 'PACK', 4900::bigint)
) AS v(category_code, name, storage, days, amount, unit, price)
JOIN ingredient_categories c ON c.code = v.category_code;

INSERT INTO manual_ingredient_expenses (
	ingredient_id, user_id, category_id, name, storage, amount, unit, price, created_at
)
SELECT i.id, i.user_id, i.category_id, i.name, i.storage, i.initial_amount, i.unit, i.price, i.created_at
FROM ingredients i
JOIN demo_ids d ON d.main_id = i.user_id
WHERE i.receipt_item_id IS NULL;

-- Use / discard logs (domain history for fridge screens; metrics use events)
INSERT INTO ingredient_logs (
	user_id, ingredient_id, type, name, amount, unit, cost_amount, created_at, category_id
)
SELECT d.main_id, i.id, 'USED', i.name, 0.200, 'KG', NULL,
       CURRENT_DATE - 1 + TIME '19:30', i.category_id
FROM demo_ids d
JOIN ingredients i ON i.user_id = d.main_id AND i.name = '쌀';

UPDATE ingredients i
SET amount = 1.800
FROM demo_ids d
WHERE i.user_id = d.main_id AND i.name = '쌀';

INSERT INTO ingredient_logs (
	user_id, ingredient_id, type, name, amount, unit, cost_amount, created_at, category_id
)
SELECT d.main_id, NULL, 'DISCARDED', '시금치', 1, 'BUNCH', 1800,
       CURRENT_DATE - 4 + TIME '08:00', c.id
FROM demo_ids d
JOIN ingredient_categories c ON c.code = 'VEGETABLE';

-- ---------------------------------------------------------------------------
-- 3. Recipes, cook path, meal plan, cart, share, notifications
-- ---------------------------------------------------------------------------
INSERT INTO recipes (user_id, source, title, servings, cook_minutes, tips, custom_options, created_at)
SELECT main_id, 'QUICK', '데모 닭가슴살 덮밥', 2, 20,
       '임박 재료를 먼저 소진하는 시연용 레시피입니다.', NULL,
       (date_trunc('week', CURRENT_DATE)::date - 4) + TIME '14:00'
FROM demo_ids;

INSERT INTO recipes (user_id, source, title, servings, cook_minutes, tips, custom_options, created_at)
SELECT main_id, 'CUSTOM', '데모 두부 된장찌개', 2, 25,
       '커스텀 생성·공유·랭킹 시연용.',
       '{"servings":2,"taste":"mild"}'::jsonb,
       (date_trunc('week', CURRENT_DATE)::date - 13) + TIME '16:00'
FROM demo_ids;

-- Meal-plan slot recipe: same timestamp as meal plan generation (yesterday 10:05).
INSERT INTO recipes (user_id, source, title, servings, cook_minutes, tips, custom_options, created_at)
SELECT main_id, 'MEAL_PLAN', '데모 아침 계란볶음밥', 1, 15, NULL, NULL,
       CURRENT_DATE - 1 + TIME '10:05'
FROM demo_ids;

-- W0 share author recipe (QUICK): between this week's Monday 00:00 and now (never future).
INSERT INTO recipes (user_id, source, title, servings, cook_minutes, tips, custom_options, created_at)
SELECT main_id, 'QUICK', '데모 주간 볶음밥', 1, 12,
       '이번 주 공유·정산 스케줄러 시연용.', NULL,
       date_trunc('week', CURRENT_TIMESTAMP)
			+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) * 0.25
FROM demo_ids;

INSERT INTO recipe_ingredients (
	recipe_id, ingredient_id, name, amount, unit, sort_order, created_at, category_code
)
SELECT r.id, i.id, v.name, v.amount, v.unit, v.sort_order,
       r.created_at, v.category_code
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
CROSS JOIN (VALUES
	('데모 닭가슴살 덮밥', '닭가슴살', '닭가슴살', 200::numeric, 'G', 0, 'MEAT'),
	('데모 닭가슴살 덮밥', '쌀', '쌀', 0.300::numeric, 'KG', 1, 'GRAIN'),
	('데모 닭가슴살 덮밥', '양파', '양파', 1::numeric, 'EA', 2, 'VEGETABLE'),
	('데모 닭가슴살 덮밥', '간장', '간장', 15::numeric, 'ML', 3, 'SEASONING')
) AS v(title, ing_name, name, amount, unit, sort_order, category_code)
JOIN ingredients i ON i.user_id = d.main_id AND i.name = v.ing_name
WHERE r.title = v.title;

INSERT INTO recipe_ingredients (
	recipe_id, ingredient_id, name, amount, unit, sort_order, created_at, category_code
)
SELECT r.id, i.id, v.name, v.amount, v.unit, v.sort_order,
       r.created_at, v.category_code
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
CROSS JOIN (VALUES
	('데모 두부 된장찌개', '두부', '두부', 1::numeric, 'EA', 0, 'BEAN_TOFU'),
	('데모 두부 된장찌개', '대파', '대파', 0.5::numeric, 'BUNCH', 1, 'VEGETABLE'),
	('데모 아침 계란볶음밥', '계란', '계란', 2::numeric, 'EA', 0, 'DAIRY_EGG'),
	('데모 아침 계란볶음밥', '쌀', '쌀', 0.200::numeric, 'KG', 1, 'GRAIN'),
	('데모 주간 볶음밥', '계란', '계란', 2::numeric, 'EA', 0, 'DAIRY_EGG'),
	('데모 주간 볶음밥', '쌀', '쌀', 0.150::numeric, 'KG', 1, 'GRAIN')
) AS v(title, ing_name, name, amount, unit, sort_order, category_code)
LEFT JOIN ingredients i ON i.user_id = d.main_id AND i.name = v.ing_name
WHERE r.title = v.title;

INSERT INTO recipe_steps (recipe_id, step_no, content, created_at)
SELECT r.id, s.step_no, s.content, r.created_at
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
CROSS JOIN (VALUES
	('데모 닭가슴살 덮밥', 1, '닭가슴살을 한입 크기로 썬다.'),
	('데모 닭가슴살 덮밥', 2, '팬에 볶은 뒤 밥과 간장을 넣고 섞는다.'),
	('데모 두부 된장찌개', 1, '두부와 대파를 넣고 된장으로 간한다.'),
	('데모 아침 계란볶음밥', 1, '계란을 풀어 밥과 함께 볶는다.'),
	('데모 주간 볶음밥', 1, '계란과 밥을 함께 볶는다.')
) AS s(title, step_no, content)
WHERE r.title = s.title;

INSERT INTO usage_logs (user_id, type, grant_id, created_at)
SELECT d.main_id, 'RECIPE', NULL::bigint, r.created_at
FROM demo_ids d
JOIN recipes r ON r.user_id = d.main_id
  AND r.title IN ('데모 닭가슴살 덮밥', '데모 두부 된장찌개', '데모 주간 볶음밥')
UNION ALL
SELECT main_id, 'MEAL_PLAN', NULL::bigint, CURRENT_DATE - 1 + TIME '10:05' FROM demo_ids
UNION ALL
SELECT main_id, 'RECIPE', NULL::bigint, CURRENT_DATE - 1 + TIME '11:00' FROM demo_ids
UNION ALL
SELECT main_id, 'RECIPE', NULL::bigint, CURRENT_DATE - 1 + TIME '21:30' FROM demo_ids;

INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, is_favorite, saved_at)
SELECT d.main_id, r.id, NULL, true, r.created_at + INTERVAL '30 minutes'
FROM demo_ids d
JOIN recipes r ON r.user_id = d.main_id AND r.title = '데모 닭가슴살 덮밥';

INSERT INTO meal_plans (
	user_id, start_date, purpose, meal_types, servings, generated_days, status, created_at, updated_at
)
SELECT main_id, CURRENT_DATE, 'BALANCED', 'BREAKFAST,DINNER', 2, 1, 'COMPLETED',
       CURRENT_DATE - 1 + TIME '10:00', CURRENT_DATE - 1 + TIME '10:05'
FROM demo_ids;

INSERT INTO meal_plan_slots (
	meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at, updated_at
)
SELECT mp.id, CURRENT_DATE, 'BREAKFAST', r.id, NULL,
       CURRENT_DATE - 1 + TIME '10:05', CURRENT_DATE - 1 + TIME '10:05'
FROM meal_plans mp
JOIN demo_ids d ON d.main_id = mp.user_id
JOIN recipes r ON r.user_id = d.main_id AND r.title = '데모 아침 계란볶음밥'
WHERE mp.start_date = CURRENT_DATE;

INSERT INTO meal_plan_slots (
	meal_plan_id, slot_date, meal_type, recipe_id, cooked_at, created_at, updated_at
)
SELECT mp.id, CURRENT_DATE, 'DINNER', r.id, NULL,
       CURRENT_DATE - 1 + TIME '10:05', CURRENT_DATE - 1 + TIME '10:05'
FROM meal_plans mp
JOIN demo_ids d ON d.main_id = mp.user_id
JOIN recipes r ON r.user_id = d.main_id AND r.title = '데모 닭가슴살 덮밥'
WHERE mp.start_date = CURRENT_DATE;

INSERT INTO cart_items (
	user_id, recipe_id, meal_plan_slot_id, category_id, name, amount, unit, created_at, updated_at
)
SELECT d.main_id, r.id, NULL, c.id, '애호박', 1, 'EA',
       CURRENT_DATE - 1 + TIME '10:06', CURRENT_DATE - 1 + TIME '10:06'
FROM demo_ids d
JOIN recipes r ON r.user_id = d.main_id AND r.title = '데모 두부 된장찌개'
JOIN ingredient_categories c ON c.code = 'VEGETABLE';

-- Shared recipes: W-2 settled+rewarded, W-1 sample, W0 for next-Monday scheduler demo
INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
SELECT r.id, '시연용 된장찌개', 'demo/seed/shared-stew.jpg', 'VISIBLE',
       (date_trunc('week', CURRENT_DATE)::date - 12) + TIME '15:00',
       (date_trunc('week', CURRENT_DATE)::date - 12) + TIME '15:00'
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
WHERE r.title = '데모 두부 된장찌개';

INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
SELECT r.id, '시연용 닭가슴살 덮밥', 'demo/seed/shared-rice.jpg', 'VISIBLE',
       (date_trunc('week', CURRENT_DATE)::date - 3) + TIME '12:00',
       (date_trunc('week', CURRENT_DATE)::date - 3) + TIME '12:00'
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
WHERE r.title = '데모 닭가슴살 덮밥';

-- W0 share: between week start and now (1/3), never in the future.
INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
SELECT r.id, '시연용 계란볶음밥', 'demo/seed/shared-egg.jpg', 'VISIBLE',
       date_trunc('week', CURRENT_TIMESTAMP)
			+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) / 3,
       date_trunc('week', CURRENT_TIMESTAMP)
			+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) / 3
FROM recipes r
JOIN demo_ids d ON d.main_id = r.user_id
WHERE r.title = '데모 주간 볶음밥';

-- Peer saves (ranking signal). W0 save at 2/3 of [week start, now]; older posts +1 day.
INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, is_favorite, saved_at)
SELECT d.peer_id, sr.recipe_id, sr.id, false,
       CASE
			WHEN sr.title = '시연용 계란볶음밥' THEN
				date_trunc('week', CURRENT_TIMESTAMP)
					+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) * 2 / 3
			ELSE sr.created_at + INTERVAL '1 day'
       END
FROM demo_ids d
JOIN shared_recipes sr ON sr.title IN ('시연용 된장찌개', '시연용 닭가슴살 덮밥', '시연용 계란볶음밥');

INSERT INTO shared_recipe_weekly_settlements (week_start, created_at)
VALUES (date_trunc('week', CURRENT_DATE)::date - 14, (date_trunc('week', CURRENT_DATE)::date - 7) + TIME '00:00');

INSERT INTO shared_recipe_weekly_ranks (
	week_start, shared_recipe_id, rank_no, save_count, created_at
)
SELECT date_trunc('week', CURRENT_DATE)::date - 14, sr.id, 1, 1,
       (date_trunc('week', CURRENT_DATE)::date - 7) + TIME '00:00'
FROM shared_recipes sr
WHERE sr.title = '시연용 된장찌개';

INSERT INTO generation_quota_grants (
	user_id, shared_recipe_id, week_start, rank_no, amount, remaining, expires_at, created_at
)
SELECT d.main_id, sr.id, date_trunc('week', CURRENT_DATE)::date - 14, 1, 10, 10,
       (date_trunc('week', CURRENT_DATE)::date - 7) + INTERVAL '1 month',
       (date_trunc('week', CURRENT_DATE)::date - 7) + TIME '00:00'
FROM demo_ids d
JOIN shared_recipes sr ON sr.title = '시연용 된장찌개';

INSERT INTO notifications (
	user_id, type, ingredient_id, meal_plan_id, message, read_at, created_at
)
SELECT d.main_id, 'EXPIRY_SOON', i.id, NULL,
       '임박한 재료가 있어요. 오늘 냉장고를 확인해 보세요.',
       NULL, CURRENT_DATE + TIME '08:00'
FROM demo_ids d
JOIN ingredients i ON i.user_id = d.main_id AND i.name = '닭가슴살';

INSERT INTO notifications (
	user_id, type, ingredient_id, meal_plan_id, message, read_at, created_at
)
SELECT d.main_id, 'MEAL_PLAN_COMPLETED', NULL, mp.id,
       '식단표 생성이 끝났어요.',
       CURRENT_DATE - 1 + TIME '10:10', CURRENT_DATE - 1 + TIME '10:05'
FROM demo_ids d
JOIN meal_plans mp ON mp.user_id = d.main_id AND mp.start_date = CURRENT_DATE;

-- ---------------------------------------------------------------------------
-- 4. Seed events (is_seed = true) for M00–M20 demo windows
-- ---------------------------------------------------------------------------
-- Helper: insert many events via VALUES joined to demo_ids.
-- occurred_at stays inside LAST_7_DAYS / TODAY relative to CURRENT_DATE.

INSERT INTO events (
	event_name, user_id, session_id, source, screen, properties,
	platform, app_version, is_seed, occurred_at, created_at
)
SELECT v.event_name, d.main_id, v.session_id, v.source, v.screen, v.properties::jsonb,
       v.platform, 'demo-seed', true, v.occurred_at, v.occurred_at
FROM demo_ids d
CROSS JOIN (VALUES
	-- Main signup aligned with users.created_at (before W-2). Recent signup → demo-seed-new.
	('signup_completed', 'demo-seed-s1', 'SERVER', NULL,
	 '{"provider":"kakao"}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '09:00'),
	('onboarding_step_completed', 'demo-seed-s1', 'CLIENT', 'onboarding_household',
	 '{"onboarding_step":"household"}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '09:05'),
	('onboarding_step_completed', 'demo-seed-s1', 'CLIENT', 'onboarding_allergy',
	 '{"onboarding_step":"allergy"}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '09:08'),
	('onboarding_completed', 'demo-seed-s1', 'SERVER', 'onboarding_allergy',
	 '{"excluded_count":2}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '09:10'),
	('login_started', 'demo-seed-s1', 'CLIENT', 'login',
	 '{"provider":"kakao","is_recent_provider":true}', 'PWA',
	 CURRENT_DATE - 1 + TIME '08:55'),
	('login_succeeded', 'demo-seed-s1', 'SERVER', 'login',
	 '{"provider":"kakao","is_new_user":false}', 'PWA',
	 CURRENT_DATE - 1 + TIME '08:56'),
	('app_opened', 'demo-seed-s1', 'CLIENT', 'splash',
	 '{"entry_source":"direct","is_standalone":true}', 'PWA',
	 CURRENT_DATE - 1 + TIME '08:54'),
	('app_opened', 'demo-seed-s2', 'CLIENT', 'splash',
	 '{"entry_source":"direct","is_standalone":true}', 'PWA',
	 CURRENT_DATE + TIME '08:00'),
	('screen_viewed', 'demo-seed-s2', 'CLIENT', 'fridge_list',
	 '{"screen_name":"fridge_list","previous_screen":"splash"}', 'PWA',
	 CURRENT_DATE + TIME '08:01'),

	-- Fridge / ingredients (M00, M05, M07, M18)
	('fridge_list_viewed', 'demo-seed-s2', 'CLIENT', 'fridge_list',
	 '{"total_count":8,"danger_count":2,"soon_count":2,"ok_count":4}', 'PWA',
	 CURRENT_DATE + TIME '08:02'),
	('ingredient_add_started', 'demo-seed-s2', 'CLIENT', 'ingredient_add',
	 '{"add_source":"manual"}', 'PWA',
	 CURRENT_DATE - 2 + TIME '10:50'),
	('ingredient_added', 'demo-seed-s2', 'SERVER', 'ingredient_add',
	 '{"add_source":"manual","category_code":"VEGETABLE","storage":"FRIDGE","has_price":true,"duration_sec":18}', 'PWA',
	 CURRENT_DATE - 2 + TIME '11:00'),
	('ingredient_added', 'demo-seed-s2', 'SERVER', 'ingredient_add',
	 '{"add_source":"receipt","category_code":"MEAT","storage":"FRIDGE","has_price":true,"duration_sec":0}', 'PWA',
	 CURRENT_DATE - 3 + TIME '19:05'),
	('ingredient_used', 'demo-seed-s2', 'SERVER', 'ingredient_consume',
	 '{"use_via":"cook","category_code":"MEAT","expiry_status":"soon","used_ratio":0.4}', 'PWA',
	 CURRENT_DATE - 1 + TIME '19:40'),
	('ingredient_used', 'demo-seed-s2', 'SERVER', 'ingredient_consume',
	 '{"use_via":"manual","category_code":"VEGETABLE","expiry_status":"danger","used_ratio":1.0}', 'PWA',
	 CURRENT_DATE - 1 + TIME '12:00'),
	('ingredient_discarded', 'demo-seed-s2', 'SERVER', 'ingredient_consume',
	 '{"category_code":"VEGETABLE","expiry_status":"danger","used_ratio":0.2,"has_price":true,"cost_amount":1800}', 'PWA',
	 CURRENT_DATE - 4 + TIME '08:00'),
	('ingredient_expired', 'demo-seed-s2', 'SERVER', NULL,
	 '{"category_code":"VEGETABLE","has_price":true}', 'PWA',
	 CURRENT_DATE - 5 + TIME '00:05'),

	-- Receipt OCR path (M03–M05, M17)
	('receipt_scan_started', 'demo-seed-s3', 'CLIENT', 'receipt_scan',
	 '{"scan_method":"camera"}', 'PWA',
	 CURRENT_DATE - 3 + TIME '18:50'),
	('receipt_scan_succeeded', 'demo-seed-s3', 'SERVER', 'receipt_loading',
	 '{"item_count":5,"food_item_count":3,"duration_ms":2400}', 'PWA',
	 CURRENT_DATE - 3 + TIME '18:52'),
	('receipt_scan_failed', 'demo-seed-s3', 'SERVER', 'receipt_scan_error',
	 '{"error_code":"RECEIPT_NOT_RECOGNIZED","duration_ms":1800}', 'PWA',
	 CURRENT_DATE - 5 + TIME '17:00'),
	('receipt_item_edited', 'demo-seed-s3', 'CLIENT', 'receipt_item_edit',
	 '{"item_index":0,"edit_field":"amount"}', 'PWA',
	 CURRENT_DATE - 3 + TIME '18:58'),
	('receipt_saved', 'demo-seed-s3', 'SERVER', 'receipt_result',
	 '{"receipt_id":1,"registered_count":3,"ocr_item_count":5,"edited_item_count":1,"deleted_item_count":1,"added_item_count":0,"duration_sec":90,"food_total_amount":12200,"cart_removed_count":0}', 'PWA',
	 CURRENT_DATE - 3 + TIME '19:05'),
	('receipt_result_abandoned', 'demo-seed-s3', 'CLIENT', 'receipt_result',
	 '{"ocr_item_count":4,"edited_item_count":0,"deleted_item_count":1,"added_item_count":0}', 'PWA',
	 CURRENT_DATE - 4 + TIME '20:00'),
	('receipt_list_viewed', 'demo-seed-s3', 'CLIENT', 'receipt_list',
	 '{"month_offset":0,"has_comparison":true}', 'PWA',
	 CURRENT_DATE - 1 + TIME '21:00'),
	('consumption_pattern_viewed', 'demo-seed-s3', 'CLIENT', 'receipt_pattern',
	 '{"month_offset":0}', 'PWA',
	 CURRENT_DATE - 1 + TIME '21:05'),

	-- Recipe / cook (M08–M10, M16, M17)
	('recipe_generate_started', 'demo-seed-s4', 'CLIENT', 'recipe_create',
	 '{"recipe_mode":"quick","servings":2,"option_count":0,"supplement_enabled":true}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 4) + TIME '13:55'),
	('recipe_generated', 'demo-seed-s4', 'SERVER', 'recipe_loading',
	 '{"recipe_id":1,"recipe_mode":"quick","is_regenerated":false,"duration_ms":4200,"expiring_used_count":2,"shortage_count":1,"remaining_quota":1}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 4) + TIME '14:00'),
	('recipe_generate_failed', 'demo-seed-s4', 'SERVER', 'recipe_generate_error',
	 '{"recipe_mode":"custom","is_regenerated":false,"error_code":"AI_UPSTREAM_ERROR","duration_ms":61000}', 'PWA',
	 CURRENT_DATE - 4 + TIME '15:00'),
	('recipe_detail_viewed', 'demo-seed-s4', 'CLIENT', 'recipe_detail',
	 '{"recipe_id":1,"detail_origin":"saved"}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 4) + TIME '14:10'),
	('cook_deduct_viewed', 'demo-seed-s4', 'CLIENT', 'cook_deduct',
	 '{"recipe_id":1,"deduct_item_count":3}', 'PWA',
	 CURRENT_DATE - 1 + TIME '19:30'),
	('cook_completed', 'demo-seed-s4', 'SERVER', 'cook_deduct',
	 '{"recipe_id":1,"deducted_count":3,"adjusted_count":0,"from_meal_plan":false}', 'PWA',
	 CURRENT_DATE - 1 + TIME '19:40'),
	('recipe_saved', 'demo-seed-s4', 'SERVER', 'recipe_detail',
	 '{"recipe_id":1,"save_source":"own","cart_added_count":0}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 4) + TIME '14:20'),

	-- Meal plan (M09–M11, M16)
	('meal_plan_setup_viewed', 'demo-seed-s5', 'CLIENT', 'meal_plan_setup',
	 '{"remaining_quota":1}', 'PWA',
	 CURRENT_DATE - 1 + TIME '09:50'),
	('meal_plan_generate_started', 'demo-seed-s5', 'CLIENT', 'meal_plan_setup',
	 '{"meal_purpose":"balanced","meal_type_count":2,"servings":2,"start_offset_days":0}', 'PWA',
	 CURRENT_DATE - 1 + TIME '09:55'),
	('meal_plan_generated', 'demo-seed-s5', 'SERVER', NULL,
	 '{"meal_plan_id":1,"meal_purpose":"balanced","meal_type_count":2,"generated_days":1,"shortage_count":1,"cart_added_count":1,"was_overwritten":false,"duration_ms":18000,"remaining_quota":0}', 'PWA',
	 CURRENT_DATE - 1 + TIME '10:05'),
	('meal_calendar_viewed', 'demo-seed-s5', 'CLIENT', 'meal_plan_calendar',
	 '{"month_offset":0,"has_plan":true}', 'PWA',
	 CURRENT_DATE + TIME '09:00'),
	('meal_slot_opened', 'demo-seed-s5', 'CLIENT', 'recipe_detail',
	 '{"meal_type":"breakfast","date_relation":"today"}', 'PWA',
	 CURRENT_DATE + TIME '09:05'),
	('meal_slot_replaced', 'demo-seed-s5', 'SERVER', 'recipe_detail',
	 '{"meal_type":"dinner","date_relation":"future","duration_ms":9000,"remaining_quota":0}', 'PWA',
	 CURRENT_DATE - 1 + TIME '11:00'),
	('meal_slot_replace_failed', 'demo-seed-s5', 'SERVER', 'recipe_generate_error',
	 '{"error_code":"MEAL_PLAN_NO_INGREDIENTS","duration_ms":500}', 'PWA',
	 CURRENT_DATE - 2 + TIME '11:00'),

	-- Cart (M12)
	('cart_item_added', 'demo-seed-s5', 'SERVER', NULL,
	 '{"cart_source":"meal_plan","item_count":1}', 'PWA',
	 CURRENT_DATE - 1 + TIME '10:06'),
	('cart_viewed', 'demo-seed-s5', 'CLIENT', 'cart_list',
	 '{"item_count":1}', 'PWA',
	 CURRENT_DATE + TIME '09:20'),
	('cart_moved_to_fridge', 'demo-seed-s5', 'SERVER', 'cart_list',
	 '{"moved_count":1,"was_select_all":true}', 'PWA',
	 CURRENT_DATE - 6 + TIME '12:00'),
	('cart_items_deleted', 'demo-seed-s5', 'CLIENT', 'cart_list',
	 '{"deleted_count":1,"was_select_all":false}', 'PWA',
	 CURRENT_DATE - 5 + TIME '12:00'),

	-- Notifications (M06)
	('notification_sent', 'demo-seed-s6', 'SERVER', NULL,
	 '{"notification_type":"expiry_soon","batch_count":1}', 'PWA',
	 CURRENT_DATE + TIME '08:00'),
	('notification_banner_clicked', 'demo-seed-s6', 'CLIENT', 'fridge_list',
	 '{"unread_count":1}', 'PWA',
	 CURRENT_DATE + TIME '08:10'),
	('notification_list_viewed', 'demo-seed-s6', 'CLIENT', 'notification_list',
	 '{"unread_count":1}', 'PWA',
	 CURRENT_DATE + TIME '08:12'),

	-- Share / ranking / reward (M13, M14, M16)
	('ranking_viewed', 'demo-seed-s7', 'CLIENT', 'recipe_ranking',
	 '{"ranking_view":"top3","ranking_sort":"popular","query_used":false}', 'PWA',
	 CURRENT_DATE - 1 + TIME '16:00'),
	('shared_write_started', 'demo-seed-s7', 'CLIENT', 'shared_write',
	 '{"recipe_id":2}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 12) + TIME '14:50'),
	('shared_recipe_published', 'demo-seed-s7', 'SERVER', 'shared_write',
	 '{"shared_recipe_id":1}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 12) + TIME '15:00'),
	-- W0 publish (keeps M13 sample inside LAST_7_DAYS regardless of weekday)
	('shared_write_started', 'demo-seed-s7', 'CLIENT', 'shared_write',
	 '{"recipe_id":3}', 'PWA',
	 date_trunc('week', CURRENT_TIMESTAMP)
		+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) * 0.30),
	('shared_recipe_published', 'demo-seed-s7', 'SERVER', 'shared_write',
	 '{"shared_recipe_id":3}', 'PWA',
	 date_trunc('week', CURRENT_TIMESTAMP)
		+ (CURRENT_TIMESTAMP - date_trunc('week', CURRENT_TIMESTAMP)) / 3),
	('shared_recipe_viewed', 'demo-seed-s7', 'CLIENT', 'shared_detail',
	 '{"shared_recipe_id":1,"view_from":"ranking","rank_bucket":"1-3"}', 'PWA',
	 CURRENT_DATE - 1 + TIME '16:05'),
	('recipe_saved', 'demo-seed-s7', 'SERVER', 'shared_detail',
	 '{"recipe_id":2,"save_source":"shared","cart_added_count":0,"shared_recipe_id":1}', 'PWA',
	 CURRENT_DATE - 1 + TIME '16:08'),
	('shared_recipe_reported', 'demo-seed-s7', 'SERVER', 'shared_report',
	 '{"shared_recipe_id":1,"report_reason":"ad_title"}', 'PWA',
	 CURRENT_DATE - 3 + TIME '18:00'),
	('weekly_reward_granted', 'demo-seed-s7', 'SERVER', NULL,
	 '{"reward_rank":1,"reward_amount":10}', 'PWA',
	 (date_trunc('week', CURRENT_DATE)::date - 7) + TIME '00:00'),

	-- Quota / errors (M16, M20)
	('quota_exceeded', 'demo-seed-s8', 'SERVER', 'recipe_create',
	 '{"limit_feature":"recipe","limit_total":2,"used_count":2}', 'PWA',
	 CURRENT_DATE - 1 + TIME '22:00'),
	('error_shown', 'demo-seed-s8', 'CLIENT', 'recipe_generate_error',
	 '{"error_code":"AI_UPSTREAM_ERROR","http_status":502,"screen_name":"recipe_generate_error"}', 'PWA',
	 CURRENT_DATE - 4 + TIME '15:01')
) AS v(event_name, session_id, source, screen, properties, platform, occurred_at);

-- Peer retention / funnel extras (M15)
INSERT INTO events (
	event_name, user_id, session_id, source, screen, properties,
	platform, app_version, is_seed, occurred_at, created_at
)
SELECT v.event_name, d.peer_id, v.session_id, v.source, v.screen, v.properties::jsonb,
       'PWA', 'demo-seed', true, v.occurred_at, v.occurred_at
FROM demo_ids d
CROSS JOIN (VALUES
	('signup_completed', 'demo-seed-peer-s1', 'SERVER', NULL,
	 '{"provider":"kakao"}',
	 (date_trunc('week', CURRENT_DATE)::date - 15) + TIME '10:00'),
	('app_opened', 'demo-seed-peer-s1', 'CLIENT', 'splash',
	 '{"entry_source":"direct","is_standalone":true}',
	 (date_trunc('week', CURRENT_DATE)::date - 14) + TIME '10:00'),
	('app_opened', 'demo-seed-peer-s2', 'CLIENT', 'splash',
	 '{"entry_source":"direct","is_standalone":true}', CURRENT_DATE - 1 + TIME '10:00'),
	('shared_recipe_viewed', 'demo-seed-peer-s2', 'CLIENT', 'shared_detail',
	 '{"shared_recipe_id":1,"view_from":"ranking","rank_bucket":"1-3"}', CURRENT_DATE - 1 + TIME '10:05')
) AS v(event_name, session_id, source, screen, properties, occurred_at);

-- Recent signup window (M01, M02, M15) — separate from main's older account
INSERT INTO events (
	event_name, user_id, session_id, source, screen, properties,
	platform, app_version, is_seed, occurred_at, created_at
)
SELECT v.event_name, d.new_id, v.session_id, v.source, v.screen, v.properties::jsonb,
       'PWA', 'demo-seed', true, v.occurred_at, v.occurred_at
FROM demo_ids d
CROSS JOIN (VALUES
	('signup_completed', 'demo-seed-new-s1', 'SERVER', NULL,
	 '{"provider":"kakao"}', CURRENT_DATE - 6 + TIME '09:00'),
	('onboarding_step_completed', 'demo-seed-new-s1', 'CLIENT', 'onboarding_household',
	 '{"onboarding_step":"household"}', CURRENT_DATE - 6 + TIME '09:05'),
	('onboarding_step_completed', 'demo-seed-new-s1', 'CLIENT', 'onboarding_allergy',
	 '{"onboarding_step":"allergy"}', CURRENT_DATE - 6 + TIME '09:08'),
	('onboarding_completed', 'demo-seed-new-s1', 'SERVER', 'onboarding_allergy',
	 '{"excluded_count":0}', CURRENT_DATE - 6 + TIME '09:10'),
	('app_opened', 'demo-seed-new-s1', 'CLIENT', 'splash',
	 '{"entry_source":"direct","is_standalone":true}', CURRENT_DATE - 5 + TIME '09:00')
) AS v(event_name, session_id, source, screen, properties, occurred_at);

COMMIT;

-- Summary (runs after commit)
SELECT 'demo_users' AS kind, count(*)::text AS value
FROM users WHERE provider_user_id LIKE 'demo-seed-%'
UNION ALL
SELECT 'demo_ingredients', count(*)::text
FROM ingredients i JOIN users u ON u.id = i.user_id WHERE u.provider_user_id = 'demo-seed-main'
UNION ALL
SELECT 'seed_events', count(*)::text
FROM events WHERE app_version = 'demo-seed' OR session_id LIKE 'demo-seed-%'
UNION ALL
SELECT 'real_events', count(*)::text FROM events WHERE is_seed = false;
