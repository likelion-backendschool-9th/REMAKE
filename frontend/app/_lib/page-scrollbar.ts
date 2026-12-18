// 문서(body) 스크롤바를 OverlayScrollbars로 바꾼다.
// 기본 스크롤바는 자리(데스크톱 Windows 약 15px)를 차지해서, 시트·모달이 열리며 스크롤을 막을 때 스크롤바가 빠지면
// 가운데 정렬된 화면(최대 480px)이 그 폭만큼 좌우로 움직였다. 겹쳐 그리는 스크롤바는 자리를 차지하지 않아 움직이지 않는다.
// 스크롤바는 스크롤할 때만 보이고 잠시 뒤 사라진다. window.scrollTo 같은 문서 스크롤 API는 그대로 쓴다.
// 폰처럼 기본 스크롤바가 원래 겹쳐 그려지는 곳에서는 바꾸지 않고 브라우저 스크롤바를 쓴다. 자리를 차지하지 않아 바꿀 까닭이 없고,
// 바꾸면 브라우저가 따로 그리는 스크롤바(삼성 인터넷의 맨 위로 버튼을 누를 때 등)와 막대가 두 개 보였다.

// 라이브러리는 하이드레이션 뒤에 받는다(loadOverlayScrollbars). 받기 전에는 브라우저 스크롤바가 보인다.

import type { OverlayScrollbars } from "overlayscrollbars";

import { loadOverlayScrollbars, overlayScrollbarOptions } from "@/lib/overlay-scrollbar";
import { setSmoothScrollStopped } from "@/lib/smooth-scroll";

let instance: OverlayScrollbars | null = null;
let savedOverflow = "";
/** html overflow로 막아 두었는지. 막은 뒤에 라이브러리가 붙어도 풀 때 html을 되돌린다 */
let lockedByHtml = false;

/** 앱이 처음 그려진 뒤 한 번 부른다(AppProviders). 라이브러리를 받은 뒤 붙는다. 돌려준 함수로 되돌린다 */
export function initPageScrollbar(): () => void {
  let created: OverlayScrollbars | null = null;
  let disposed = false;
  void loadOverlayScrollbars().then((create) => {
    if (disposed || !create) return;
    created = create(
      // 기본 스크롤바가 겹쳐 그려지면(폰·태블릿) 붙이지 않는다. 그때 created는 바로 정리된 상태다
      { target: document.body, cancel: { nativeScrollbarsOverlaid: true } },
      {
        ...overlayScrollbarOptions,
      },
    );
    instance = created;
  });
  return () => {
    disposed = true;
    created?.destroy();
    if (instance === created) instance = null;
  };
}

/**
 * 뒤 화면 스크롤을 막거나 푼다(useDialogLayer). OverlayScrollbars가 붙어 있으면 그 overflow 옵션으로 막아
 * 화면 폭이 그대로다. 붙지 않았으면(라이브러리를 받기 전, 폰처럼 기본 스크롤바가 겹쳐 그려져 붙이지 않음) html overflow로 막는다.
 * 폰은 스크롤바가 자리를 차지하지 않아 막아도 화면 폭이 그대로다. 데스크톱에서 라이브러리를 받기 전에 막으면
 * 그동안만 브라우저 스크롤바 폭만큼 움직인다.
 * 휠·터치 스크롤(Lenis, lib/smooth-scroll)도 함께 멈춘다. 멈추지 않으면 막힌 뒤 화면을 코드로 계속 굴린다.
 */
export function setPageScrollLocked(locked: boolean) {
  setSmoothScrollStopped(locked);
  const html = document.documentElement;
  // 라이브러리가 붙기 전에 막았으면 html로 막았다. 그 사이 붙었더라도 html을 먼저 되돌린다
  if (!locked && lockedByHtml) {
    html.style.overflow = savedOverflow;
    lockedByHtml = false;
  }
  if (instance && !instance.state().destroyed) {
    const overflow = locked ? "hidden" : "scroll";
    instance.options({ overflow: { x: overflow, y: overflow } });
    return;
  }
  if (locked && !lockedByHtml) {
    savedOverflow = html.style.overflow;
    html.style.overflow = "hidden";
    lockedByHtml = true;
  }
}
