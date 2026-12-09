"use client";

import type { ReactNode } from "react";

import { PageTransition } from "@/components/PageTransition/PageTransition";

/**
 * /user 하위 화면이 바뀔 때마다 다시 마운트된다. PageTransition(enter/exit)을 여기 둔다(#390).
 * layout.tsx는 이동해도 남아 전환이 돌지 않으므로 template에 둔다.
 */
export default function UserTemplate({ children }: { children: ReactNode }) {
  return <PageTransition>{children}</PageTransition>;
}
