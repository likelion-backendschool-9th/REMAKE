-- 운영자 보상 횟수 조정을 generation_quota_grants에 남긴다. 기존 주간 보상 행은 grant_type 기본값으로 그대로 맞는다.
ALTER TABLE generation_quota_grants
    ADD COLUMN grant_type varchar(20) NOT NULL DEFAULT 'WEEKLY_REWARD',
    ADD COLUMN reason varchar(255),
    ADD COLUMN admin_id bigint REFERENCES users(id),
    ALTER COLUMN week_start DROP NOT NULL,
    ALTER COLUMN rank_no DROP NOT NULL;

ALTER TABLE generation_quota_grants DROP CONSTRAINT ck_quota_grants_reward;
ALTER TABLE generation_quota_grants DROP CONSTRAINT ck_quota_grants_remaining;

ALTER TABLE generation_quota_grants
    ADD CONSTRAINT ck_quota_grants_type CHECK (grant_type IN ('WEEKLY_REWARD', 'ADMIN_ADJUST')),
    -- 주간 보상은 순위별 횟수(10/6/3)를 지킨다. 운영자 조정은 주·순위 없이 사유와 처리자를 필수로 가진다.
    ADD CONSTRAINT ck_quota_grants_reward CHECK (
        (grant_type = 'WEEKLY_REWARD' AND week_start IS NOT NULL AND rank_no IS NOT NULL AND (
            (rank_no = 1 AND amount = 10) OR (rank_no = 2 AND amount = 6) OR (rank_no = 3 AND amount = 3)))
        OR (grant_type = 'ADMIN_ADJUST' AND week_start IS NULL AND rank_no IS NULL AND shared_recipe_id IS NULL
            AND admin_id IS NOT NULL AND reason IS NOT NULL AND length(trim(reason)) > 0 AND amount <> 0)
    ),
    -- 증가 행은 남은 횟수가 있고, 감소 행은 기록용이라 남은 횟수가 0이다(감소분은 다른 행에서 뺀다).
    ADD CONSTRAINT ck_quota_grants_remaining CHECK (
        (grant_type = 'WEEKLY_REWARD' AND remaining BETWEEN 0 AND amount)
        OR (grant_type = 'ADMIN_ADJUST' AND amount > 0 AND remaining BETWEEN 0 AND amount)
        OR (grant_type = 'ADMIN_ADJUST' AND amount < 0 AND remaining = 0)
    );
