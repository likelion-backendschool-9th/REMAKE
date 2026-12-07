-- #632: 신규 담기에서 재료별 g/ml로 환산했는지 보존한다. 기존 수량·단위는 바꾸지 않는다.
-- 구 버전이 작성하는 행도 false로 들어가도록 기본값을 유지한다. 냉장고에는 이 열을 추가하지 않는다.
ALTER TABLE cart_items ADD COLUMN approximate boolean NOT NULL DEFAULT false;
