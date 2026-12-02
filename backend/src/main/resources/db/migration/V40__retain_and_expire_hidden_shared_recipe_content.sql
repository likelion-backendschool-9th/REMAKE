-- 최초 운영자 위반 확인 시각만 사용한다. updated_at/배포 시각으로 보관 기한을 재시작하지 않는다.
ALTER TABLE shared_recipes ADD COLUMN hidden_at timestamp, ADD COLUMN content_purged_at timestamp;
UPDATE shared_recipes p SET hidden_at = evidence.hidden_at
FROM (
    SELECT shared_recipe_id, min(handled_at) AS hidden_at
    FROM shared_recipe_reports WHERE status = 'DONE' AND result = 'VIOLATION'
    GROUP BY shared_recipe_id
) evidence WHERE p.id = evidence.shared_recipe_id AND p.status = 'HIDDEN';
-- 근거 없는 기존 숨김 행은 NULL로 남긴다. 새 정책 활성화 전에 운영 이력으로 보정해야 한다.
ALTER TABLE shared_recipes DROP CONSTRAINT ck_shared_recipes_content;
ALTER TABLE shared_recipes ADD CONSTRAINT ck_shared_recipes_content CHECK (
    (status = 'DELETED' AND title IS NULL AND image_key IS NULL)
    OR (status = 'VISIBLE' AND title IS NOT NULL AND length(trim(title)) > 0 AND image_key IS NOT NULL AND content_purged_at IS NULL)
    OR (status = 'HIDDEN' AND (
        (content_purged_at IS NULL AND title IS NOT NULL AND length(trim(title)) > 0 AND image_key IS NOT NULL)
        OR (content_purged_at IS NOT NULL AND hidden_at IS NOT NULL AND content_purged_at >= hidden_at + interval '30 days'
            AND title IS NULL AND image_key IS NULL)
    ))
);
CREATE INDEX idx_shared_recipes_hidden_retention ON shared_recipes (hidden_at, id)
    WHERE status = 'HIDDEN' AND content_purged_at IS NULL;
