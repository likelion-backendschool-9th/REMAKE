-- 재료 사전의 개별 식재료 이미지(#542). 스키마만 추가하고 이미지 값(시드)은 별도 마이그레이션이 넣는다.
-- ingredient_catalog.image_url: 사전 이름과 정확히 일치하는 재료의 이미지 경로. NULL이면 카테고리 이미지를 쓴다.
-- ingredients.image_url: 등록 또는 이름 수정 시 사전 image_url을 복사해 둔 스냅샷. 사전 값이 나중에 바뀌어도 이미 등록된 재료는 바뀌지 않는다.
--   사전에 없거나 사전 image_url이 NULL이면 NULL이고, 기존 재료는 채우지 않는다(NULL = 카테고리 이미지).
ALTER TABLE ingredient_catalog ADD COLUMN image_url varchar(500);
ALTER TABLE ingredients ADD COLUMN image_url varchar(500);
