import type { ReactNode } from "react";

/**
 * /user 세그먼트 template. 화면 전환(ViewTransition)은 각 page.tsx의 PageTransition이 담당한다(#390).
 * layout은 이동해도 남아 enter/exit가 안 돌고, 이 template만으로는 같은 영역 안 이동(목록→상세)에서
 * remount되지 않아 전환이 빠지므로 page 쪽에 둔다.
 */
export default function UserTemplate({ children }: { children: ReactNode }) {
  return children;
}
