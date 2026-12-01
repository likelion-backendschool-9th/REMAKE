-- 운영자 상태 변경과 작성자 내용 수정을 구분한다. 기존 글은 수정 이력이 없다.
ALTER TABLE shared_recipes ADD COLUMN edited_at timestamp;
