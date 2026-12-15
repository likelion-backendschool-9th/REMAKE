"use client";

import type { ReactNode } from "react";
import { ViewTransition } from "react";

import { NAV_BACK, NAV_FORWARD, NAV_TAB } from "@/lib/nav-transition";

type PageTransitionProps = {
  children: ReactNode;
};

/**
 * /user 화면 이동 시 앞·뒤 슬라이드와 탭 페이드를 건다(#390).
 * 각 `page.tsx`에서 감싼다 — layout·`/user/template`은 같은 영역 안 이동에서
 * remount되지 않아 enter/exit가 빠진다. page가 바뀌며 ViewTransition이 마운트/언마운트돼야 한다.
 */
export function PageTransition({ children }: PageTransitionProps) {
  return (
    <ViewTransition
      enter={{
        [NAV_FORWARD]: NAV_FORWARD,
        [NAV_BACK]: NAV_BACK,
        [NAV_TAB]: NAV_TAB,
        default: "none",
      }}
      exit={{
        [NAV_FORWARD]: NAV_FORWARD,
        [NAV_BACK]: NAV_BACK,
        [NAV_TAB]: NAV_TAB,
        default: "none",
      }}
      default="none"
    >
      {children}
    </ViewTransition>
  );
}
