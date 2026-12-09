// 문서 스크롤을 부드럽게 이어 준다(Lenis). 문서 스크롤바는 그대로 OverlayScrollbars가 그린다(lib/page-scrollbar).
// - PC 마우스 휠과 폰·태블릿 터치 모두 Lenis가 움직인다(syncTouch). 손을 떼면 Lenis의 관성으로 이어서 멈춘다.
// - 두 손가락 확대, 확대해 둔 화면을 미는 것은 브라우저에 맡긴다(virtualScroll). Lenis가 막으면 확대가 안 된다.
// - 화면 안 스크롤 상자(시트 목록, OverlayScroll, 휠 피커 등)는 Lenis가 건드리지 않고 기본 스크롤로 넘긴다(allowNestedScroll).
//   따로 막을 곳은 data-lenis-prevent를, 터치만 막을 곳은 data-lenis-prevent-touch를 붙인다(예: DraggableSheet).
// - 화면 전체를 덮는 드로워는 문서 대신 그 안을 굴리므로 상자에 Lenis를 따로 붙인다(initNestedSmoothScroll, OverlayScroll smooth).
// - 시트·모달이 뒤 화면 스크롤을 막는 동안은 멈춘다(setPageScrollLocked → setSmoothScrollStopped).
// - "동작 줄이기"를 켠 사용자는 부드럽게 하지 않는다(respectReducedMotion 기본값).
// - 켜져 있는 동안 html에 lenis 클래스가 붙고, globals.css가 그동안 CSS scroll-behavior: smooth를 끈다.

import Lenis from "lenis";

let lenis: Lenis | null = null;
let stopped = false;

/** 확대 중이 아니고 손가락 하나일 때만 Lenis가 터치를 받는다. 휠은 늘 받는다 */
function isSingleFingerUnzoomed(event: WheelEvent | TouchEvent) {
  if (!("touches" in event)) return true;
  return event.touches.length <= 1 && (window.visualViewport?.scale ?? 1) <= 1.01;
}

/** 문서와 드로워가 같이 쓰는 설정. 휠·터치 모두 부드럽게, 안쪽 스크롤 상자와 확대는 기본 동작에 맡긴다 */
const SHARED_OPTIONS = {
  autoRaf: true,
  syncTouch: true,
  allowNestedScroll: true,
  virtualScroll: ({ event }: { event: WheelEvent | TouchEvent }) => isSingleFingerUnzoomed(event),
  // 끝 위치를 그때그때 내용 높이로 잰다. 문서는 html·body가 height: 100%라 크기 변화 감지가 늦고,
  // 드로워는 묶음을 여닫을 때 내용 높이가 바로 바뀐다
  naiveDimensions: true,
} as const;

/** 앱이 처음 그려진 뒤 한 번 부른다(AppProviders). 돌려준 함수로 되돌린다 */
export function initSmoothScroll(): () => void {
  const created = new Lenis({
    ...SHARED_OPTIONS,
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

/**
 * 화면 전체를 덮는 스크롤 상자(드로워)를 문서처럼 부드럽게 굴린다. 드로워가 열린 동안 문서 Lenis는 멈춰 있고
 * 안쪽 상자는 기본 스크롤로 넘기므로(allowNestedScroll), 상자의 뷰포트(wrapper)·내용(content)에 따로 만든다.
 * 돌려준 함수로 되돌린다(드로워가 닫힐 때)
 */
export function initNestedSmoothScroll(wrapper: HTMLElement, content: HTMLElement): () => void {
  const created = new Lenis({ ...SHARED_OPTIONS, wrapper, content });
  return () => created.destroy();
}

/** 뒤 화면 스크롤을 막는 동안 멈추고, 풀면 다시 켠다 */
export function setSmoothScrollStopped(value: boolean) {
  stopped = value;
  if (!lenis) return;
  if (value) lenis.stop();
  else lenis.start();
}
