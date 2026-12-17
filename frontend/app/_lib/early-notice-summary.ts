// 상단 탭 화면(냉장고·영수증·레시피·식단표·장바구니)을 새로 열 때 알림 요약(API 43)을 하이드레이션 전에 부른다.
// 알림 띠는 TabScreenHeader가 그리는데, 그 쿼리는 하이드레이션이 끝난 뒤(효과 단계)에야 요청을 보낸다.
// 장바구니·영수증처럼 띠 문구가 가장 큰 글자인 화면은 첫 큰 그림(LCP)이 이 응답을 기다리므로, 앱 공통 모듈을 읽을 때 같은 쿼리를 미리 시작한다.
// 공용 프로바이더에 두는 것은 체크리스트 예외다(frontend-performance §1). 탭 헤더 모듈에 두면 하이드레이션 도중에 실행돼 요청이 거의 앞당겨지지 않았다.
// 받은 값은 메모리 QueryClient에만 둔다(frontend-performance §3). 요청은 공통 API 클라이언트로 보내 타임아웃·refresh 처리가 같다.
// MSW 모드에서는 목 서버가 준비되기 전이라 보내지 않는다. 다른 화면은 띠가 없어 보내지 않는다.

import type { QueryClient } from "@tanstack/react-query";

import { notificationSummaryOptions } from "@/api/notifications";
import { env } from "@/lib/env";
import { MAIN_TABS } from "@/lib/navigation";

export function prefetchNoticeSummaryOnFirstLoad(getClient: () => QueryClient) {
  if (typeof window === "undefined" || env.apiMocking) return;
  const { pathname } = window.location;
  if (!MAIN_TABS.some((tab) => tab.href === pathname)) return;
  void getClient().prefetchQuery(notificationSummaryOptions);
}
