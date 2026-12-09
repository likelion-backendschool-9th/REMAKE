"use client";

import type { ReactNode } from "react";
import { ViewTransition } from "react";

import { NAV_BACK, NAV_FORWARD, NAV_TAB } from "@/lib/nav-transition";

type PageTransitionProps = {
  children: ReactNode;
};

/**
 * /user 화면 이동 시 앞·뒤 슬라이드와 탭 페이드를 건다(#390).
 * layout이 아니라 template/page 쪽에 둔다 — layout은 이동해도 남아 enter/exit가 안 돈다.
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
