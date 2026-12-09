// 온보딩을 마친 직후 냉장고 위에 사용 가이드(코치 마크)를 한 번 띄우기 위한 신호.
// 온보딩 "완료"(API 4 성공)에서 켜고, /user 공통 CoachMarkHost가 냉장고(HOME_PATH)에 도착하면 띄운다. 닫으면 끈다.
// 메모리에만 둔다(브라우저 저장소에 남기지 않음): 온보딩은 계정마다 한 번만 마칠 수 있으니 이 신호도 한 번만 켜지고,
// 가이드를 보던 중 새로고침하거나 앱을 다시 열면 다시 나오지 않는다(처음이자 마지막).

/**
 * true면 코치 마크를 계정당 한 번이 아니라 들어올 때마다 띄운다(시연 영상 촬영용, 2026-12-09 결정).
 * - 사용 가이드: 냉장고(HOME_PATH)에 들어올 때마다(온보딩 신호와 관계없이)
 * - 레시피 공유 안내(lib/recipe-share-coach-mark): 저장한 레시피 상세를 열 때마다(본 기록을 남기지 않음)
 * false로 되돌리면 예전처럼 한 번만 뜬다.
 */
export const COACH_MARK_EVERY_VISIT = true;

let requested = false;
const listeners = new Set<() => void>();

function notify() {
  for (const listener of listeners) listener();
}

/** 온보딩 완료 직후 부른다. 냉장고에 도착하면 사용 가이드가 열린다 */
export function requestCoachMark() {
  requested = true;
  notify();
}

/** 사용 가이드를 닫을 때 부른다. 다시 열리지 않는다 */
export function dismissCoachMark() {
  requested = false;
  notify();
}

export function isCoachMarkRequested(): boolean {
  return requested;
}

export function subscribeCoachMark(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
