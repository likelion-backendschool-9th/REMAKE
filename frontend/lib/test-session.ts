// 1·2차 테스트 진행 상태(/test). 이 기기에서 어떤 테스트 계정으로 시작했는지와 테스터가 "완료"로 표시한 과제를 둔다.
// 화면 안내용일 뿐이고, 과제 성공·실패 수치는 서버 이벤트(E34·E40·E53 등)로 센다. 테스트가 끝나면 /test와 함께 지운다.

import { todayInKst } from "@/lib/dayjs";

export const TEST_PATH = "/test";

export const TEST_RATING_PATH = "/test/rating";

// 과제 순서는 AI 레시피 → 영수증 → 식단표다(2026-12-01 사용자 결정). 인덱스 목록이 이 순서를 따른다.
// "테스트 시작"은 과제 화면이 아니라 냉장고(앱 첫 화면)로 보낸다. 과제 화면까지 가는 길도 테스트 대상이다(2026-12-02 사용자 결정).
export const TEST_TASKS = [
  {
    id: "recipe",
    title: "AI 레시피 만들기",
    description:
      "냉장고 재료로 AI 레시피를 만들고, 요리를 마친 뒤 재료 차감까지 해 주세요. 재료를 차감하면 완료돼요.",
  },
  {
    id: "receipt",
    title: "영수증으로 재료 등록하기",
    description:
      "영수증 화면에서 영수증을 첨부해 냉장고에 재료를 등록해 주세요. 테스트 영수증이 자동으로 첨부돼요.",
  },
  {
    id: "meal-plan",
    title: "AI 식단표 만들기",
    description: "AI로 며칠 치 식단표를 만들어 주세요.",
  },
] as const;

export type TestTaskId = (typeof TEST_TASKS)[number]["id"];

// done = 체크된 과제 전부, auto = 그중 시스템이 과제 성공을 보고 켠 것(잠겨서 풀 수 없다, #453). auto에 없는 것은 테스터가 직접 체크한 것
// startedOn = 이 체크를 시작한 날(한국 날짜). 날짜가 바뀌면 체크를 새로 시작한다(2차 테스트 때 1차의 잠긴 체크가 남지 않게, #453)
// ratingPrompt = 자동 체크로 과제 3개가 다 찼을 때 켜는 "평가 하기" 토스트 표시. "평가 하기"를 누르거나 별점 페이지에 들어갈 때까지 남는다(#472)
type TestSession = {
  loginId: string;
  done: TestTaskId[];
  auto: TestTaskId[];
  startedOn: string;
  ratingPrompt: boolean;
};

const KEY = "remake.test.session";
// 이 탭에서 /test를 열었는지. 탭을 닫으면 사라지고, 일반 화면으로 바로 들어온 경우에는 없다.
const ENTERED_KEY = "remake.test.entered";
const listeners = new Set<() => void>();
// 자동 체크로 과제가 새로 완료됐을 때 알릴 곳(과제별 완료 토스트, #480). 저장하지 않는 일회성 알림이라 새로고침 뒤에는 다시 오지 않는다
const completedListeners = new Set<(taskId: TestTaskId) => void>();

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
            // 옛 저장값에는 auto가 없다. 그때 체크된 것은 모두 직접 체크로 읽는다
            auto:
              "auto" in parsed && Array.isArray(parsed.auto) ? (parsed.auto as TestTaskId[]) : [],
            // 옛 저장값에는 startedOn이 없다. 빈 값이면 오늘과 달라서 다음에 새로 시작한다
            startedOn:
              "startedOn" in parsed && typeof parsed.startedOn === "string" ? parsed.startedOn : "",
            ratingPrompt: "ratingPrompt" in parsed && parsed.ratingPrompt === true,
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
  const today = todayInKst();
  // 같은 계정이어도 날짜가 바뀌었으면(1차 → 2차) 체크를 새로 시작한다
  const keep = current?.loginId === loginId && current.startedOn === today;
  write({
    loginId,
    done: keep ? current.done : [],
    auto: keep ? current.auto : [],
    startedOn: today,
    ratingPrompt: keep ? current.ratingPrompt : false,
  });
}

/**
 * 저장된 세션을 읽되, 날짜가 바뀌었으면 체크를 비우고 오늘부터 새로 시작한다(로그인은 그대로).
 * /test를 열 때와 자동 체크를 켜기 전에 부른다.
 */
function readFresh(): TestSession | null {
  const current = read();
  if (!current) return null;
  const today = todayInKst();
  if (current.startedOn === today) return current;
  const fresh = {
    loginId: current.loginId,
    done: [],
    auto: [],
    startedOn: today,
    ratingPrompt: false,
  };
  write(fresh);
  return fresh;
}

/** /test 화면이 열릴 때 호출한다. 날짜가 바뀌었으면 지난 체크를 지운다. */
export function refreshTestSessionDate() {
  readFresh();
}

export function toggleTestTaskDone(taskId: TestTaskId) {
  const current = read();
  if (!current) return;
  // 시스템이 켠 체크는 풀 수 없다
  if (current.auto.includes(taskId)) return;
  const done = current.done.includes(taskId)
    ? current.done.filter((id) => id !== taskId)
    : [...current.done, taskId];
  write({ ...current, done });
}

/**
 * 과제 성공이 확인됐을 때 그 과제의 체크를 켜고 잠근다(#453). 켜기만 한다: 이미 자동이면 아무 일도 하지 않고,
 * 직접 체크였으면 자동으로 바꾼다. 테스트 세션이 없으면(일반 사용자) 아무 일도 하지 않는다.
 * 과제 성공 수치는 서버 이벤트로 세므로 이 체크는 화면 안내용이다.
 */
export function markTestTaskAuto(taskId: TestTaskId) {
  const current = readFresh();
  if (!current || current.auto.includes(taskId)) return;
  const done = current.done.includes(taskId) ? current.done : [...current.done, taskId];
  // 이 자동 체크로 과제 3개가 처음 다 찼을 때만 "평가 하기" 토스트를 띄운다. 직접 체크로 다 찬 경우는 /test에 이미 "테스트 완료"가 있다
  const completedNow = current.done.length < TEST_TASKS.length && done.length === TEST_TASKS.length;
  write({
    ...current,
    done,
    auto: [...current.auto, taskId],
    ratingPrompt: current.ratingPrompt || completedNow,
  });
  // 과제별 완료 토스트: 직접 체크해 둔 과제가 자동으로 바뀐 경우와 3개째(위 "평가 하기" 토스트가 대신한다)는 알리지 않는다
  if (!current.done.includes(taskId) && !completedNow) {
    for (const listener of completedListeners) listener(taskId);
  }
}

/** 자동 체크로 과제가 새로 완료될 때마다 불린다(3개째 제외). 돌려준 함수로 그만 듣는다 */
export function subscribeTestTaskCompleted(listener: (taskId: TestTaskId) => void) {
  completedListeners.add(listener);
  return () => {
    completedListeners.delete(listener);
  };
}

/** "평가 하기" 토스트를 닫는다("평가 하기"를 눌렀거나 별점 페이지에 들어왔을 때) */
export function dismissTestRatingPrompt() {
  const current = read();
  if (!current?.ratingPrompt) return;
  write({ ...current, ratingPrompt: false });
}

/**
 * 테스트 진행 표시(이 기기의 테스트 세션과 이 탭의 /test 진입)를 지운다. 소셜 로그인이 성공했을 때 부른다(#577).
 * 테스터는 테스트 계정만 쓰므로, 소셜 로그인을 했다면 이 브라우저는 더 이상 테스트 중이 아니다.
 * 남겨 두면 로그인이 풀리거나 로그아웃할 때 /test로 가고, 버그 신고 버튼이 보인다.
 */
export function clearTestSession() {
  try {
    sessionStorage.removeItem(ENTERED_KEY);
  } catch {
    // 저장소를 못 쓰는 브라우저에서는 표시도 남지 않는다
  }
  write(null);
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

/**
 * 이 탭에서 테스트를 진행 중인지: 테스트 세션이 있고(localStorage) 이 탭에서 /test를 열었다(sessionStorage).
 * 테스트 세션은 소셜 로그인 때(clearTestSession, #577)만 지워지고 그 전까지 브라우저에 남으므로, 테스트 중에만
 * 화면 동작을 바꾸는 곳(테스트 영수증 첨부, 과제 토스트 등)은 이 값을 본다. 다른 탭에서 /test를 써 본 브라우저로
 * 일반 화면을 열어도 바뀌지 않게 한다(#480 리뷰).
 */
export function isTestingInThisTab(): boolean {
  return hasTestSession() && hasTestEntered();
}
