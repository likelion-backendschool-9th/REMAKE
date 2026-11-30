-- ERD v4에 맞춰 인증 스키마를 정리한다(#171). 머지된 V4는 고치지 않고 새 번호로 바꾼다.
--  * users.status(ACTIVE/SUSPENDED) 제거. 계정 제재는 user_sanctions로 두고 앱 차단은 보류
--  * refresh_tokens.revoked_at 제거. 로그아웃은 행 삭제

-- 이미 취소 표시된 리프레시는 유효 토큰이 되면 안 되므로 컬럼을 지우기 전에 함께 지운다.
DELETE FROM refresh_tokens WHERE revoked_at IS NOT NULL;

ALTER TABLE users DROP COLUMN status;

ALTER TABLE refresh_tokens DROP COLUMN revoked_at;
