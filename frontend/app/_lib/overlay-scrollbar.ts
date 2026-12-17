// 문서 스크롤(lib/page-scrollbar)과 화면 안 스크롤 상자가 같은 막대를 쓰게 옵션과 라이브러리 불러오기를 한곳에 둔다.
// 모양은 globals.css의 .os-theme-remake.

import type { OverlayScrollbars, PartialOptions } from "overlayscrollbars";

let loading: Promise<typeof OverlayScrollbars | null> | null = null;

/**
 * 라이브러리(gzip 약 13KB)는 첫 화면 JS에 넣지 않고 하이드레이션 뒤 처음 부를 때 받는다. 모든 화면이 하이드레이션 전에
 * 받던 JS에서 빠진다. 막대는 스크롤할 때만 보여서 조금 늦게 붙어도 화면은 같다.
 * 붙기 전에는 기본 스크롤로 움직인다(OverlayScroll은 overlayScroll.module.css의 :not([data-overlayscrollbars-viewport]),
 * 문서는 브라우저 스크롤바). 받지 못하면(오프라인, 배포 직후 옛 조각 404) null이고 계속 기본 스크롤을 쓴다.
 */
export function loadOverlayScrollbars(): Promise<typeof OverlayScrollbars | null> {
  loading ??= import("overlayscrollbars").then(
    (module) => module.OverlayScrollbars,
    () => {
      loading = null;
      return null;
    },
  );
  return loading;
}

export const overlayScrollbarOptions = {
  scrollbars: {
    theme: "os-theme-remake",
    // 스크롤할 때만 보인다. 처음 스크롤하기 전에는 숨긴다
    autoHide: "scroll",
    autoHideSuspend: true,
  },
} satisfies PartialOptions;

/** 세로 스크롤은 가로 막대를 만들지 않고, 가로 스크롤은 세로 막대를 만들지 않는다 */
export function overlayScrollbarOptionsFor(axis: "x" | "y"): PartialOptions {
  return {
    ...overlayScrollbarOptions,
    overflow: axis === "x" ? { x: "scroll", y: "hidden" } : { x: "hidden", y: "scroll" },
  };
}
