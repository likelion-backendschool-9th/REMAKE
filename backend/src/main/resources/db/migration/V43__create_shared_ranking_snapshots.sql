-- 조회 세션의 순서·순위만 보관한다. 제목·사진·검색어 원문은 복사하지 않는다.
CREATE TABLE shared_ranking_snapshots (
    id uuid PRIMARY KEY,
    user_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    query_hash varchar(64) NOT NULL,
    week_start timestamp NOT NULL,
    created_at timestamp NOT NULL
);
CREATE INDEX idx_shared_ranking_snapshots_created ON shared_ranking_snapshots(created_at);
CREATE TABLE shared_ranking_snapshot_items (
    snapshot_id uuid NOT NULL REFERENCES shared_ranking_snapshots(id) ON DELETE CASCADE,
    shared_recipe_id bigint NOT NULL REFERENCES shared_recipes(id) ON DELETE CASCADE,
    rank_no integer NOT NULL CHECK (rank_no BETWEEN 1 AND 100),
    previous_rank integer,
    PRIMARY KEY (snapshot_id, rank_no),
    UNIQUE (snapshot_id, shared_recipe_id)
);
