// #703: 대상 판별과 일회성 상태. UI·테스트 로그인 세션·기존 사용 가이드와 독립적이다.
// COACH_MARK_EVERY_VISIT(lib/coach-mark)이면 본 기록을 보지도 남기지도 않아 상세를 열 때마다 뜬다.
import { COACH_MARK_EVERY_VISIT } from "./coach-mark";

export { COACH_MARK_EVERY_VISIT };

type Viewer = { userId: number; provider: string };

// #726: 전체 로그인 계정에 적용한다. 기존 이력을 보존하도록 키 버전은 유지한다.
export const RECIPE_SHARE_COACH_AUDIENCE: "tester10" | "all" = "all";
export const recipeShareCoachStorageKey = (userId: number) =>
  `remake:recipe-share-coach:v1:user:${userId}`;

export function isRecipeShareCoachEligible(viewer: Viewer | null | undefined): boolean {
  if (!viewer || !Number.isSafeInteger(viewer.userId) || viewer.userId <= 0) return false;
  return (
    String(RECIPE_SHARE_COACH_AUDIENCE) === "all" ||
    (viewer.provider === "TEST" && viewer.userId === 10)
  );
}

type Request = { userId: number; recipeId: number };
let pending: Request | null = null;
let owner: symbol | null = null;
const shownInTab = new Set<number>();
const listeners = new Set<() => void>();
const notify = () => listeners.forEach((listener) => listener());

function canPersistUnseen(userId: number): boolean {
  if (typeof window === "undefined") return false;
  if (COACH_MARK_EVERY_VISIT) return true;
  if (shownInTab.has(userId)) return false;
  try {
    return window.localStorage.getItem(recipeShareCoachStorageKey(userId)) === null;
  } catch {
    // 저장소를 읽을 수 없으면 안내하지 않는다. 생성·저장은 계속 사용할 수 있다.
    return false;
  }
}

/** 대상 저장 레시피 상세가 준비되면 요청한다. 생성·저장 콜백에서는 부르지 않는다. */
export function requestRecipeShareCoach(viewer: Viewer | undefined, recipeId: number) {
  if (!isRecipeShareCoachEligible(viewer) || !viewer || !canPersistUnseen(viewer.userId)) return;
  if (pending?.userId === viewer.userId && pending.recipeId === recipeId) return;
  pending = { userId: viewer.userId, recipeId };
  owner = null;
  notify();
}

export function getRecipeShareCoachRequest() {
  return pending;
}

export function subscribeRecipeShareCoach(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** Strict Mode·중복 마운트에서도 표시할 레이어는 하나다. 이 시점에는 이력을 쓰지 않는다. */
export function claimRecipeShareCoach(request: Request, token: symbol): boolean {
  if (pending !== request || owner !== null || !canPersistUnseen(request.userId)) return false;
  owner = token;
  return true;
}

export function releaseRecipeShareCoach(token: symbol) {
  if (owner === token) owner = null;
}

/** 실제 배치·그리기를 확인한 뒤 기록한다. 저장 실패 시에도 같은 탭에서는 반복하지 않는다. */
export function markRecipeShareCoachDisplayed(request: Request, token: symbol): boolean {
  if (pending !== request || owner !== token) return false;
  if (COACH_MARK_EVERY_VISIT) {
    pending = null;
    notify();
    return true;
  }
  shownInTab.add(request.userId);
  try {
    window.localStorage.setItem(recipeShareCoachStorageKey(request.userId), "shown");
  } catch {
    // 표시 후 브라우저가 저장을 거부해도 메모리의 이력은 유지한다.
  }
  pending = null;
  notify();
  return true;
}

export function discardRecipeShareCoach(request: Request) {
  if (pending !== request) return;
  pending = null;
  owner = null;
  notify();
}
