// 로그아웃(API 3, POST /user/auth/logout → 204). 설정의 로그아웃 확인 모달이 부른다.
// 순서(blueprint §11): E16 logout_confirmed → 남은 이벤트를 로그인 쿠키가 있을 때 모두 보냄 → 로그인 표시 끄기 → 로그아웃 API.
// 로그아웃 API가 실패하면 로그인 쿠키가 남아 있으므로 로그인 표시를 되돌리고 오류를 던진다(화면이 오류를 알린다).
// 성공하면 서비스 워커가 저장해 둔 API 응답(Serwist defaultCache의 "apis", app/sw.ts)을 지운다.
// 지우지 않으면 오프라인일 때 다음 사람이 이전 계정의 응답을 볼 수 있다. 쿼리 캐시는 메모리에만 있어 화면을 새로 열면 사라진다.
// clearSessionBestEffort는 계정 정지(#548)처럼 안내만 남기고 쿠키를 지울 때 쓴다. 실패해도 던지지 않는다.

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import { flushEvents, setEventsAuthenticated, track } from "@/lib/events";
import { stopMealPlanWatch } from "@/lib/meal-plan-generation-watch";

const API_RESPONSE_CACHE = "apis";

async function clearApiResponseCache(): Promise<void> {
  if (typeof caches !== "undefined") {
    await caches.delete(API_RESPONSE_CACHE).catch(() => undefined);
  }
}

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
  await clearApiResponseCache();
}

/**
 * 계정 정지 등으로 로그인 화면으로 보낼 때 쿠키·API 캐시만 지운다(#548).
 * 로그아웃 이벤트를 남기지 않고, 실패해도 호출한 쪽이 안내·이동을 이어 가게 오류를 삼킨다.
 * reportAuthFailure: false로 ACCOUNT_SUSPENDED 처리가 다시 돌지 않게 한다.
 */
export async function clearSessionBestEffort(): Promise<void> {
  setEventsAuthenticated(false);
  try {
    unwrap(
      await api.POST("/api/v1/user/auth/logout", {
        fetch: createApiFetch(TIMEOUT_MS.default, { reportAuthFailure: false }),
      }),
    );
  } catch {
    // 이미 쿠키가 없거나 네트워크 오류여도 정지 안내는 띄운다
  }
  await clearApiResponseCache();
}
