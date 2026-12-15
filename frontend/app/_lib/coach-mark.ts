// 로그인하고 서비스에 처음 들어왔을 때 냉장고 위에 사용 가이드(코치 마크)를 한 번 띄우기 위한 신호.
// 소셜 로그인 성공(OAuthCallbackContainer, 바로 냉장고로 갈 때)과 온보딩 "완료"(API 4 성공)에서 켜고,
// /user 공통 CoachMarkHost가 냉장고(HOME_PATH)에 도착하면 띄운다. 닫으면 끈다.
// 메모리에만 둔다(브라우저 저장소에 남기지 않음): 로그인할 때마다 한 번 켜지고, 닫은 뒤에는 냉장고를 오가도
// 다시 나오지 않는다. 가이드를 보던 중 새로고침하거나 로그인한 채로 앱을 다시 열어도 다시 나오지 않는다.

let requested = false;
const listeners = new Set<() => void>();

function notify() {
  for (const listener of listeners) listener();
}

/** 로그인 성공·온보딩 완료 직후 부른다. 냉장고에 도착하면 사용 가이드가 열린다 */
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
