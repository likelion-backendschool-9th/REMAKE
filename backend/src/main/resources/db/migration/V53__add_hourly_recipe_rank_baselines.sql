-- 시간별 변동 기준은 주간 보상 확정 기록 및 사용자별 페이징 세션과 분리한다.
CREATE TABLE shared_recipe_hourly_rank_batches (
    baseline_at timestamp PRIMARY KEY,
    created_at timestamp NOT NULL
);
CREATE TABLE shared_recipe_hourly_rank_items (
    baseline_at timestamp NOT NULL REFERENCES shared_recipe_hourly_rank_batches(baseline_at) ON DELETE CASCADE,
    shared_recipe_id bigint NOT NULL REFERENCES shared_recipes(id) ON DELETE CASCADE,
    rank_no integer NOT NULL CHECK (rank_no BETWEEN 1 AND 100),
    PRIMARY KEY (baseline_at, shared_recipe_id),
    UNIQUE (baseline_at, rank_no)
);
-- 배포 중 구 버전이 새로 만드는 세션도 구분한다. 구 버전 INSERT에는 기본값 0을 쓴다.
ALTER TABLE shared_ranking_snapshots ADD COLUMN comparison_version integer NOT NULL DEFAULT 0;
