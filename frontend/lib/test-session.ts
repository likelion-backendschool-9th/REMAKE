// 1·2차 테스트 진행 상태(/test). 이 기기에서 어떤 테스트 계정으로 시작했는지와 테스터가 "완료"로 표시한 과제를 둔다.
// 화면 안내용일 뿐이고, 과제 성공·실패 수치는 서버 이벤트(E34·E40·E53 등)로 센다. 테스트가 끝나면 /test와 함께 지운다.

export const TEST_PATH = "/test";

export const TEST_RATING_PATH = "/test/rating";

// 과제 순서는 AI 레시피 → 영수증 → 식단표다(2026-12-01 사용자 결정). 인덱스와 "시작하기"가 이 순서를 따른다.
export const TEST_TASKS = [
  {
    id: "recipe",
    title: "AI 레시피 만들기",
    description: "냉장고에 있는 재료로 AI 레시피를 만들어 주세요.",
    href: "/user/recipe/saved-recipes",
  },
  {
    id: "receipt",
    title: "영수증으로 재료 등록하기",
    description: "받은 영수증 이미지를 올려서 냉장고에 재료를 등록해 주세요.",
    href: "/user/receipt/receipts",
  },
  {
    id: "meal-plan",
    title: "AI 식단표 만들기",
    description: "AI로 며칠치 식단표를 만들어 주세요.",
    href: "/user/meal-plan/calendar",
  },
] as const;

export type TestTaskId = (typeof TEST_TASKS)[number]["id"];

type TestSession = { loginId: string; done: TestTaskId[] };

const KEY = "remake.test.session";
// 이 탭에서 /test를 열었는지. 탭을 닫으면 사라지고, 일반 화면으로 바로 들어온 경우에는 없다.
const ENTERED_KEY = "remake.test.entered";
const listeners = new Set<() => void>();

// useSyncExternalStore는 같은 값이면 같은 참조를 받아야 해서, 읽은 문자열이 같으면 이전 객체를 돌려준다
let cachedRaw: string | null = null;
let cachedSession: TestSession | null = null;

function read(): TestSession | null {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(KEY);
  } catch {
    return null; // 저장소를 못 쓰는 브라우저(사생활 보호 모드 등)
  }
  if (raw === cachedRaw) return cachedSession;
  cachedRaw = raw;
  try {
    const parsed: unknown = raw ? JSON.parse(raw) : null;
    cachedSession =
      typeof parsed === "object" &&
      parsed !== null &&
      "loginId" in parsed &&
      typeof parsed.loginId === "string"
        ? {
            loginId: parsed.loginId,
            done:
              "done" in parsed && Array.isArray(parsed.done) ? (parsed.done as TestTaskId[]) : [],
          }
        : null;
  } catch {
    cachedSession = null;
  }
  return cachedSession;
}

function write(session: TestSession | null) {
  try {
    if (session) localStorage.setItem(KEY, JSON.stringify(session));
    else localStorage.removeItem(KEY);
  } catch {
    // 저장하지 못해도 테스트 진행은 막지 않는다(화면 안내만 사라짐)
  }
  for (const listener of listeners) listener();
}

export function getTestSession(): TestSession | null {
  return typeof window === "undefined" ? null : read();
}

export function subscribeTestSession(listener: () => void) {
  listeners.add(listener);
  window.addEventListener("storage", listener);
  return () => {
    listeners.delete(listener);
    window.removeEventListener("storage", listener);
  };
}

/** 테스트 계정으로 로그인했을 때. 다른 계정이면 완료 표시를 새로 시작한다 */
export function startTestSession(loginId: string) {
  const current = read();
  write({ loginId, done: current?.loginId === loginId ? current.done : [] });
}

export function toggleTestTaskDone(taskId: TestTaskId) {
  const current = read();
  if (!current) return;
  const done = current.done.includes(taskId)
    ? current.done.filter((id) => id !== taskId)
    : [...current.done, taskId];
  write({ ...current, done });
}

/** 이 기기에서 테스트를 진행 중인지(로그인이 풀렸을 때 /test로 돌려보낼지 정할 때 쓴다) */
export function hasTestSession(): boolean {
  return getTestSession() !== null;
}

/** /test 화면이 열릴 때 호출한다. 이 탭에서 테스트로 들어왔다는 표시만 남긴다. */
export function markTestEntered() {
  try {
    sessionStorage.setItem(ENTERED_KEY, "1");
  } catch {
    // 저장소를 못 쓰면 버그 신고 버튼만 보이지 않는다
  }
}

/** 이 탭에서 /test를 열었는지. 서버 렌더에서는 항상 아니다. */
export function hasTestEntered(): boolean {
  if (typeof window === "undefined") return false;
  try {
    return sessionStorage.getItem(ENTERED_KEY) === "1";
  } catch {
    return false;
  }
}

export function subscribeTestEntered(listener: () => void) {
  window.addEventListener("storage", listener);
  return () => window.removeEventListener("storage", listener);
}
