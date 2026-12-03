// 로그아웃(API 3, POST /user/auth/logout → 204). 설정의 로그아웃 확인 모달이 부른다.
// 순서(blueprint §11): E16 logout_confirmed → 남은 이벤트를 로그인 쿠키가 있을 때 모두 보냄 → 로그인 표시 끄기 → 로그아웃 API.
// 로그아웃 API가 실패하면 로그인 쿠키가 남아 있으므로 로그인 표시를 되돌리고 오류를 던진다(화면이 오류를 알린다).
// 성공하면 서비스 워커가 저장해 둔 API 응답(Serwist defaultCache의 "apis", app/sw.ts)을 지운다.
// 지우지 않으면 오프라인일 때 다음 사람이 이전 계정의 응답을 볼 수 있다. 쿼리 캐시는 메모리에만 있어 화면을 새로 열면 사라진다.

import { api, unwrap } from "@/lib/api/client";
import { flushEvents, setEventsAuthenticated, track } from "@/lib/events";
import { stopMealPlanWatch } from "@/lib/meal-plan-generation-watch";

const API_RESPONSE_CACHE = "apis";

export async function logout(): Promise<void> {
  track("logout_confirmed");
  // 이벤트 전송이 실패해도 로그아웃은 진행한다
  await flushEvents("logout").catch(() => undefined);
  setEventsAuthenticated(false);
  // 공용 기기에서 다음 계정에게 이전 생성 결과 토스트가 뜨지 않게 감시를 지운다
  stopMealPlanWatch();
  try {
    unwrap(await api.POST("/api/v1/user/auth/logout"));
  } catch (error) {
    setEventsAuthenticated(true);
    throw error;
  }
  if (typeof caches !== "undefined") {
    await caches.delete(API_RESPONSE_CACHE).catch(() => undefined);
  }
}
