-- Usability test: clean the test accounts before a round (by default tester01-20 before the 2nd round, 12/7).
-- Deletes what testers made in the 1st round (recipes, meal plans, receipts, ingredients, cart, notifications,
-- generation usage) and puts back the same 15 seed ingredients the fridge gets at the first login.
-- Without this, the 2nd round starts with the 1st round's meal plan on the calendar, so the /test meal-plan task is
-- checked automatically (#453) and the "평가 하기" toast shows before the tester makes a new plan (#472).
--
-- Kept
-- - users rows: the metric SQL links events to testers by provider_user_id. Deleting users would also CASCADE-delete
--   satisfaction scores, reviews, and bug reports.
-- - events: no foreign keys, so the deletes below never touch them. Rounds are split by the period in the metric SQL.
-- - test_satisfaction_scores / test_satisfaction_reviews / test_bug_reports: split by `round`.
--   Scores and reviews of one round are deleted only when reset_score_round is set (step 3).
-- - Onboarding (user_excluded_ingredients), plans (subscriptions, subscription_payments), admin grants (generation_quota_grants).
--
-- How to run
-- 1. Save the 1st-round results first (usability_test_tasks.sql, usability_test_satisfaction.sql, usability_test_bug_reports.sql).
-- 2. Check the DB time zone is Asia/Seoul (`SHOW timezone;`). LOCALTIMESTAMP below is the created/requested time.
-- 3. Set the parameters in step 0.
--    - tester_pattern: the accounts to clean. Default tester01-20 (the metric accounts). To include the smoke/spare
--      accounts too, use '^tester(0[1-9]|1[0-9]|2[0-4])$' (tester01-24).
--    - seed_base_date: the day testers use the accounts (seed expiry dates count from it, as they count from the login
--      day in the app).
--    - reset_score_round: leave NULL to keep every satisfaction score and review. Set it to a round (1 or 2) only when
--      testers must submit that round again: the rating page sends a tester who already saved all 12 scores of the
--      current round to the "already finished" notice. The round comes from the date (round 2 from 2026-12-07), so the
--      2nd round starts empty without this. Deleted scores are lost, so do not set 1 after real 1st-round results exist.
-- 4. Run the whole file. It ends with ROLLBACK, so nothing changes. Check the last result
--    (ingredients 15, everything else 0; scores and reviews of reset_score_round 0), then change ROLLBACK to COMMIT
--    and run it again.
-- 5. Clear /test on the testers' devices too (browser storage `remake.test.session`). The server cannot clear it.
--    A session from another day resets itself when /test opens, but clearing it avoids any leftover state.
--
-- When it stops
-- - If another user's meal plan uses a tester recipe (meal_plan_slots RESTRICT) or an admin sanction points to a tester's
--   shared recipe (user_sanctions), the delete fails and the whole transaction rolls back. Step 0 shows both first.

BEGIN;

-- 0. Targets and parameters ---------------------------------------------------
CREATE TEMP TABLE cleanup_params ON COMMIT DROP AS
SELECT '^tester(0[1-9]|1[0-9]|20)$'::text AS tester_pattern,
	DATE '2026-12-07' AS seed_base_date,
	NULL::smallint AS reset_score_round;

CREATE TEMP TABLE cleanup_users ON COMMIT DROP AS
SELECT id AS user_id, provider_user_id
FROM users
WHERE provider = 'TEST' AND provider_user_id ~ (SELECT tester_pattern FROM cleanup_params);

CREATE TEMP TABLE cleanup_recipes ON COMMIT DROP AS
SELECT r.id FROM recipes r JOIN cleanup_users t ON t.user_id = r.user_id;

CREATE TEMP TABLE cleanup_shared ON COMMIT DROP AS
SELECT s.id FROM shared_recipes s WHERE s.recipe_id IN (SELECT id FROM cleanup_recipes);

-- 0-1. Blockers: both must be 0
SELECT 'blocker: other users meal_plan_slots using tester recipes' AS check_name, COUNT(*) AS n
FROM meal_plan_slots s JOIN meal_plans m ON m.id = s.meal_plan_id
WHERE s.recipe_id IN (SELECT id FROM cleanup_recipes) AND m.user_id NOT IN (SELECT user_id FROM cleanup_users)
UNION ALL
SELECT 'blocker: user_sanctions on tester shared recipes', COUNT(*)
FROM user_sanctions WHERE shared_recipe_id IN (SELECT id FROM cleanup_shared)
UNION ALL
SELECT 'info: other users saved_recipes to be removed (they saved a tester recipe)', COUNT(*)
FROM saved_recipes
WHERE recipe_id IN (SELECT id FROM cleanup_recipes) AND user_id NOT IN (SELECT user_id FROM cleanup_users);

-- 1. Images: queue them for deletion like the app does (the schedulers delete them from storage)
INSERT INTO receipt_image_deletions (image_key, requested_at)
SELECT r.image_key, LOCALTIMESTAMP
FROM receipts r JOIN cleanup_users t ON t.user_id = r.user_id
WHERE r.image_key IS NOT NULL
ON CONFLICT (image_key) DO NOTHING;

INSERT INTO shared_recipe_photo_deletions (image_key, requested_at)
SELECT s.image_key, LOCALTIMESTAMP
FROM shared_recipes s
WHERE s.id IN (SELECT id FROM cleanup_shared) AND s.image_key IS NOT NULL
ON CONFLICT (image_key) DO NOTHING;

-- 2. Screen data (referencing rows first)
DELETE FROM cart_items WHERE user_id IN (SELECT user_id FROM cleanup_users);
DELETE FROM notifications WHERE user_id IN (SELECT user_id FROM cleanup_users);
-- Recipes testers saved + tester recipes other users saved (recipe_id is RESTRICT, so they would block the recipe delete)
DELETE FROM saved_recipes
WHERE user_id IN (SELECT user_id FROM cleanup_users) OR recipe_id IN (SELECT id FROM cleanup_recipes);
-- Shared recipes: reports and weekly ranks CASCADE, the link from admin grants is SET NULL
DELETE FROM shared_recipes WHERE id IN (SELECT id FROM cleanup_shared);
-- Meal plans: slots CASCADE
DELETE FROM meal_plans WHERE user_id IN (SELECT user_id FROM cleanup_users);
-- Recipes: ingredients and steps CASCADE
DELETE FROM recipes WHERE id IN (SELECT id FROM cleanup_recipes);
-- Generation usage: the meal-plan quota is monthly, so without this the 2nd round starts with fewer plans left
DELETE FROM usage_logs WHERE user_id IN (SELECT user_id FROM cleanup_users);

-- 3. Fridge and receipts
DELETE FROM ingredient_logs WHERE user_id IN (SELECT user_id FROM cleanup_users);
DELETE FROM manual_ingredient_expenses WHERE user_id IN (SELECT user_id FROM cleanup_users);
-- Receipt items CASCADE, ingredients.receipt_item_id is SET NULL
DELETE FROM receipts WHERE user_id IN (SELECT user_id FROM cleanup_users);
-- Same-receipt guard: 2nd-round testers use the same receipt images, so these rows must go or the receipt is refused
DELETE FROM receipt_first_applications WHERE user_id IN (SELECT user_id FROM cleanup_users);
DELETE FROM ingredients WHERE user_id IN (SELECT user_id FROM cleanup_users);

-- 3-1. Satisfaction scores and reviews of reset_score_round (nothing when it is NULL)
DELETE FROM test_satisfaction_scores
WHERE user_id IN (SELECT user_id FROM cleanup_users) AND round = (SELECT reset_score_round FROM cleanup_params);
DELETE FROM test_satisfaction_reviews
WHERE user_id IN (SELECT user_id FROM cleanup_users) AND round = (SELECT reset_score_round FROM cleanup_params);

-- 4. Put back the 15 seed ingredients (same values as the former test-account fridge seed, #376, removed in #717; unit and category from the catalog)
-- Unlike the app seed, no ingredient_added (is_seed=true) event is written. Seed events are excluded from the metrics anyway.
INSERT INTO ingredients (user_id, category_id, receipt_item_id, name, storage, expiration_date, amount, initial_amount, unit, price, created_at, updated_at)
SELECT t.user_id, c.category_id, NULL, s.name, s.storage, p.seed_base_date + s.expires_in_days, s.amount, s.amount, c.unit, NULL, LOCALTIMESTAMP, LOCALTIMESTAMP
FROM cleanup_users t
CROSS JOIN cleanup_params p
CROSS JOIN (VALUES
	('돼지고기', 'FRIDGE',  600::numeric,  2),
	('두부',     'FRIDGE',    1::numeric,  1),
	('애호박',   'FRIDGE',    1::numeric,  3),
	('달걀',     'FRIDGE',   10::numeric, 14),
	('양파',     'PANTRY',    3::numeric, 20),
	('대파',     'FRIDGE',    1::numeric,  7),
	('감자',     'PANTRY',    4::numeric, 20),
	('당근',     'FRIDGE',    2::numeric, 10),
	('김치',     'FRIDGE',  500::numeric, 30),
	('닭가슴살', 'FREEZER', 400::numeric, 30),
	('소금',     'PANTRY',  500::numeric, 365),
	('설탕',     'PANTRY', 1000::numeric, 365),
	('간장',     'PANTRY',  500::numeric, 180),
	('식용유',   'PANTRY',  900::numeric, 180),
	('고추장',   'FRIDGE',  500::numeric, 180)
) AS s(name, storage, amount, expires_in_days)
JOIN ingredient_catalog c ON c.name = s.name;

-- 5. Check: rows left per tester (ingredients 15, the rest 0; events and bug reports are kept,
--    scores and reviews are kept except the reset_score_round ones)
SELECT t.provider_user_id,
	(SELECT COUNT(*) FROM ingredients x WHERE x.user_id = t.user_id) AS ingredients,
	(SELECT COUNT(*) FROM recipes x WHERE x.user_id = t.user_id) AS recipes,
	(SELECT COUNT(*) FROM meal_plans x WHERE x.user_id = t.user_id) AS meal_plans,
	(SELECT COUNT(*) FROM saved_recipes x WHERE x.user_id = t.user_id) AS saved,
	(SELECT COUNT(*) FROM receipts x WHERE x.user_id = t.user_id) AS receipts,
	(SELECT COUNT(*) FROM receipt_first_applications x WHERE x.user_id = t.user_id) AS first_apps,
	(SELECT COUNT(*) FROM cart_items x WHERE x.user_id = t.user_id) AS cart,
	(SELECT COUNT(*) FROM notifications x WHERE x.user_id = t.user_id) AS notifications,
	(SELECT COUNT(*) FROM usage_logs x WHERE x.user_id = t.user_id) AS usage_logs,
	(SELECT COUNT(*) FROM ingredient_logs x WHERE x.user_id = t.user_id) AS ingredient_logs,
	(SELECT COUNT(*) FROM manual_ingredient_expenses x WHERE x.user_id = t.user_id) AS expenses,
	(SELECT COUNT(*) FROM events x WHERE x.user_id = t.user_id) AS events_kept,
	(SELECT COUNT(*) FROM test_satisfaction_scores x WHERE x.user_id = t.user_id AND x.round = 1) AS scores_round1,
	(SELECT COUNT(*) FROM test_satisfaction_scores x WHERE x.user_id = t.user_id AND x.round = 2) AS scores_round2,
	(SELECT COUNT(*) FROM test_satisfaction_reviews x WHERE x.user_id = t.user_id AND x.round = 1) AS reviews_round1,
	(SELECT COUNT(*) FROM test_satisfaction_reviews x WHERE x.user_id = t.user_id AND x.round = 2) AS reviews_round2,
	(SELECT COUNT(*) FROM test_bug_reports x WHERE x.user_id = t.user_id) AS bug_reports_kept
FROM cleanup_users t
ORDER BY t.provider_user_id;

-- If the result is right, change this to COMMIT and run the file again
ROLLBACK;
