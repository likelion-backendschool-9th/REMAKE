// 문서 스크롤(lib/page-scrollbar)과 화면 안 스크롤 상자가 같은 막대를 쓰게 옵션을 한곳에 둔다.
// 모양은 globals.css의 .os-theme-remake.

import type { PartialOptions } from "overlayscrollbars";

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
