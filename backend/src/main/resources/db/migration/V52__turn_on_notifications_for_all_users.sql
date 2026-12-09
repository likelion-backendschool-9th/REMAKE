-- 알림 받기 설정을 없앴다(PR #702 리뷰: 피그마 12/8에서 계정 화면 토글 제거, 식단표 알림 때문에 알림은 모두 받음).
-- 이미 끈 회원도 소비기한·저장하지 않은 레시피 알림을 받도록 모두 켠다.
-- 서버 코드는 이 열을 더 읽거나 쓰지 않는다. 배포 중 이전 버전이 읽을 수 있어 열은 지우지 않는다(NOT NULL DEFAULT true 유지).
UPDATE users SET notification_enabled = true WHERE notification_enabled = false;
