-- 프론트 이벤트 중복 저장 막기. 프론트는 이벤트마다 id(client_event_id, 보통 UUID)를 만들어 보낸다.
-- 페이지를 떠날 때 보낸 묶음은 응답을 받지 못해 다음 페이지가 같은 묶음을 다시 보내므로(받았는지 모르면 다시 보냄),
-- 같은 회원의 같은 id는 한 번만 저장한다(EventPersistenceAdapter의 ON CONFLICT DO NOTHING).
-- 서버 이벤트와 id를 보내지 않는 이전 앱은 NULL이라 거르지 않는다(부분 유일 인덱스).
ALTER TABLE events ADD COLUMN client_event_id VARCHAR(64);

CREATE UNIQUE INDEX uk_events_user_client_event ON events (user_id, client_event_id)
	WHERE client_event_id IS NOT NULL;
