-- 180일 지난 원본 이벤트 삭제(EventRetentionService)가 created_at 범위로 지울 행을 찾는다.
-- 인덱스가 없으면 매일 하루치를 찾으려고 테이블 전체를 읽는다.
-- BRIN은 쓰지 않는다: 오래된 행을 지우면 빈 페이지에 새 행이 다시 들어가 페이지마다 최솟값·최댓값 범위가 넓어지고,
-- 하루치를 찾는 데도 테이블 대부분을 읽게 된다(성능 측정: 100만 행 기준 BRIN 10,880블록·39ms, B-tree 70블록·0.5ms).
-- 기존 (event_name, occurred_at)·(user_id, occurred_at) 인덱스는 지표 조회용으로 그대로 둔다.
CREATE INDEX idx_events_created_at ON events (created_at);
