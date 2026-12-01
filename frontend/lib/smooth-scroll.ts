// PC 마우스 휠 스크롤을 부드럽게 이어 준다(Lenis). 문서 스크롤바는 그대로 OverlayScrollbars가 그린다(lib/page-scrollbar).
// - 마우스(호버·정밀 포인터)가 있는 기기에서만 켠다. 폰·태블릿 터치는 OS 관성 스크롤 그대로다(syncTouch 끔).
// - 화면 안 스크롤 상자(시트 목록, OverlayScroll, 휠 피커 등)는 Lenis가 건드리지 않고 기본 스크롤로 넘긴다(allowNestedScroll).
//   따로 막을 곳은 data-lenis-prevent를 붙인다.
// - 시트·모달이 뒤 화면 스크롤을 막는 동안은 멈춘다(setPageScrollLocked → setSmoothScrollStopped).
// - "동작 줄이기"를 켠 사용자는 부드럽게 하지 않는다(respectReducedMotion 기본값).

import Lenis from "lenis";

let lenis: Lenis | null = null;
let stopped = false;

/** 앱이 처음 그려진 뒤 한 번 부른다(AppProviders). 돌려준 함수로 되돌린다 */
export function initSmoothScroll(): () => void {
  if (!window.matchMedia("(hover: hover) and (pointer: fine)").matches) return () => {};
  const created = new Lenis({
    autoRaf: true,
    allowNestedScroll: true,
    // html·body가 height: 100%라 크기 변화 감지가 늦다. 끝 위치를 그때그때 문서 높이로 잰다
    naiveDimensions: true,
    // 링크로 화면을 옮기면 남은 관성을 끊는다(새 화면이 이전 화면의 스크롤을 이어받지 않게)
    stopInertiaOnNavigate: true,
  });
  if (stopped) created.stop();
  lenis = created;
  return () => {
    created.destroy();
    if (lenis === created) lenis = null;
  };
}

/** 뒤 화면 스크롤을 막는 동안 멈추고, 풀면 다시 켠다 */
export function setSmoothScrollStopped(value: boolean) {
  stopped = value;
  if (!lenis) return;
  if (value) lenis.stop();
  else lenis.start();
}
