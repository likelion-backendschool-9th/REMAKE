// 이벤트 세션(events.md session_id): 30분 동안 이벤트가 없으면 새 세션.
// 탭을 여러 개 열어도 같은 세션이 되게 localStorage에 둔다. 저장소를 못 쓰면(사생활 보호 모드 등) 메모리에만 둔다.

const SESSION_KEY = "remake.events.session";
export const SESSION_IDLE_MS = 30 * 60 * 1000;

type StoredSession = { id: string; lastActiveAt: number };

let memorySession: StoredSession | null = null;

/**
 * 세션 id·이벤트 id(clientEventId)에 쓰는 무작위 값. 영문·숫자·-만 쓴다(서버가 받는 이벤트 id 모양).
 * crypto.randomUUID는 https·localhost에서만 있다. 휴대폰으로 http 사설 IP에 붙는 개발 환경을 위해 대신할 값을 만든다
 */
export function randomId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`;
}

function isStoredSession(value: unknown): value is StoredSession {
  return (
    typeof value === "object" &&
    value !== null &&
    "id" in value &&
    typeof value.id === "string" &&
    "lastActiveAt" in value &&
    typeof value.lastActiveAt === "number"
  );
}

function readSession(): StoredSession | null {
  try {
    const raw = localStorage.getItem(SESSION_KEY);
    if (raw === null) return memorySession;
    const parsed: unknown = JSON.parse(raw);
    return isStoredSession(parsed) ? parsed : null;
  } catch {
    return memorySession;
  }
}

function writeSession(session: StoredSession) {
  memorySession = session;
  try {
    localStorage.setItem(SESSION_KEY, JSON.stringify(session));
  } catch {
    // 저장소를 못 쓰면 메모리 값만 쓴다
  }
}

/** 이벤트가 생길 때 부른다. 마지막 이벤트에서 30분이 넘었으면 새 세션 ID를 만들고, 아니면 지금 세션을 이어 간다 */
export function touchSession(now: number = Date.now()): string {
  const current = readSession();
  const session =
    current && now - current.lastActiveAt < SESSION_IDLE_MS
      ? { id: current.id, lastActiveAt: now }
      : { id: randomId(), lastActiveAt: now };
  writeSession(session);
  return session.id;
}
