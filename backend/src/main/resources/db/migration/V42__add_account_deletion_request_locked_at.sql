-- 계정 삭제 인증번호를 5번째로 틀린 시각(#442). 이때부터 10분 동안 인증번호 재전송과 삭제 확인을 막는다.
-- 이미 5번 틀린 기존 행은 NULL로 두며, 그 번호는 지금처럼 다시 쓸 수 없다.

ALTER TABLE account_deletion_requests ADD COLUMN locked_at timestamp;
