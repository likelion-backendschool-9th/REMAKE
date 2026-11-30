// 실제 전송 어댑터(#332). 트래커 큐의 이벤트를 이벤트 배치 수집 — POST /api/v1/user/events로 보낸다.
// 한 번에 최대 50개(트래커가 자름), 202 { accepted, rejected }. platform·app_version·화면 코드는 공통 헤더로 간다(lib/api/fetch.ts).
// 트래킹은 화면을 막지 않는다: 실패해도 던지지 않고 keep(큐에 둠)·drop(버림)만 돌려준다.

import { api } from "@/lib/api/client";
import { ApiError, isApiError } from "@/lib/api/errors";
import { createApiFetch } from "@/lib/api/fetch";
import { env } from "@/lib/env";

import type { ClientEvent, EventTransport, SendResult } from "./tracker";

/** 이벤트 요청 하나를 기다리는 시간. 화면 요청보다 짧게 둔다(일반 요청 서버 제한 10초) */
const EVENTS_TIMEOUT_MS = 10_000;
/** 로그인이 없어 401을 받으면 이만큼 쉬었다가 다시 본다. 로그인 전 화면에서 30초마다 401을 쌓지 않게 한다 */
const AUTH_RETRY_MS = 60_000;
/** 서버 오류·한도 초과·시간 초과 뒤 쉬는 시간. 실패가 이어질수록 늘린다 */
const RETRY_DELAYS_MS = [30_000, 60_000, 120_000, 300_000] as const;
/** 서버 오류가 이만큼 이어지면 그 묶음은 버린다(같은 묶음이 큐를 계속 막지 않게) */
const MAX_SERVER_FAILURES = 5;
/**
 * 수집 API가 마지막으로 로그인을 받아 줬는지. 새로고침해도 이어지게 탭 저장소에 둔다.
 * 떠날 때(keepalive) 큐를 먼저 빼도 되는지 판단할 때 쓴다(로그인 전 이벤트 유실·로그인 뒤 중복 방지)
 */
const AUTH_KEY = "remake.events.authed";

/** 보낸 결과. 응답이 없으면(네트워크·시간 초과) post가 ApiError를 던진다 */
type PostResult = { status: number; code: string | null; rejected: number };

export type PostEvents = (events: ClientEvent[], keepalive: boolean) => Promise<PostResult>;

// 뒤에서 도는 요청이라 로그인이 없을 때 로그인 화면으로 보내지 않는다. 액세스 만료면 refresh 한 번은 한다
const eventsFetch = createApiFetch(EVENTS_TIMEOUT_MS, { reportAuthFailure: false });

/** 수집 API가 로그인된 요청을 받아 줬는지(탭 저장소). 없으면 false */
export function isEventsAuthenticated(): boolean {
  try {
    return sessionStorage.getItem(AUTH_KEY) === "1";
  } catch {
    return false;
  }
}

/**
 * 로그인 확인 표시를 바꾼다. 2xx면 true, 401·로그아웃이면 false.
 * 로그아웃 직후 false로 두지 않으면 로그인 화면 새로고침에서 로그인 전 이벤트를 먼저 빼 버린다
 */
export function setEventsAuthenticated(authed: boolean): void {
  try {
    if (authed) sessionStorage.setItem(AUTH_KEY, "1");
    else sessionStorage.removeItem(AUTH_KEY);
  } catch {
    // 사생활 보호 모드 등: 표시를 못 쓰면 로그인 전으로 본다(유실보다 중복이 덜 해롭다)
  }
}

/** API 56 요청. 응답이 실패면 코드를 읽어 돌려주고, 네트워크·시간 초과는 ApiError를 그대로 던진다 */
const postEvents: PostEvents = async (events, keepalive) => {
  const { data, error, response } = await api.POST("/api/v1/user/events", {
    body: {
      events: events.map((event) => ({
        name: event.name,
        screen: event.screen ?? undefined,
        properties: event.properties,
        occurredAt: event.occurredAt,
        sessionId: event.sessionId,
      })),
    },
    keepalive,
    fetch: eventsFetch,
  });
  if (response.ok) return { status: response.status, code: null, rejected: data?.rejected ?? 0 };
  return {
    status: response.status,
    code: ApiError.fromBody(error, response.status).code,
    rejected: 0,
  };
};

function warnDev(message: string) {
  if (env.isDev) console.warn(`[events] ${message}`);
}

type ApiTransportOptions = {
  /** 실제 요청 대신 끼울 함수(검증용). 기본은 API 56 호출 */
  post?: PostEvents;
  /** 현재 시각(ms). 검증용 */
  now?: () => number;
  /** 지금 온라인인지. 기본은 navigator.onLine */
  isOnline?: () => boolean;
};

/**
 * 결과별 처리:
 * - 202: sent. 서버가 모르는 이름이라 버린 수(rejected)는 개발 서버에서만 알린다
 * - 401(로그인 없음·만료): keep, 60초 쉼. 로그인 전 이벤트는 큐에 남았다가 로그인 뒤 그 회원으로 보낸다
 * - 429·5xx·시간 초과: keep, 30초→1분→2분→5분 쉼. 5번 이어지면 그 묶음은 drop
 * - 오프라인: keep. 온라인이 되면 다시 보낸다(실패로 세지 않음)
 * - 그 밖 4xx(400 INVALID_INPUT, 413 EVENT_BATCH_TOO_LARGE 등): drop. 다시 보내도 같은 결과라서
 */
export function createApiTransport({
  post = postEvents,
  now = () => Date.now(),
  isOnline = () => typeof navigator === "undefined" || navigator.onLine !== false,
}: ApiTransportOptions = {}): EventTransport {
  let pausedUntil = 0;
  let serverFailures = 0;

  const pause = (ms: number) => {
    pausedUntil = now() + ms;
  };

  const failOnServer = (): SendResult => {
    serverFailures += 1;
    if (serverFailures >= MAX_SERVER_FAILURES) {
      warnDev(`서버 오류가 ${MAX_SERVER_FAILURES}번 이어져 이번 묶음은 버렸어요`);
      serverFailures = 0;
      pausedUntil = 0;
      return "drop";
    }
    pause(RETRY_DELAYS_MS[Math.min(serverFailures, RETRY_DELAYS_MS.length) - 1]);
    return "keep";
  };

  return {
    isReady: () => isOnline() && now() >= pausedUntil,
    isAuthenticated: isEventsAuthenticated,
    send: async (events, { keepalive }) => {
      let result: PostResult;
      try {
        result = await post(events, keepalive);
      } catch (error) {
        if (isApiError(error) && error.code === "NETWORK_OFFLINE") return "keep";
        if (error instanceof DOMException && error.name === "AbortError") return "keep";
        // 시간 초과(CLIENT_TIMEOUT)나 알 수 없는 오류는 서버 실패처럼 세어 쉬었다가 다시 보낸다
        return failOnServer();
      }

      if (result.status >= 200 && result.status < 300) {
        serverFailures = 0;
        pausedUntil = 0;
        setEventsAuthenticated(true);
        if (result.rejected > 0)
          warnDev(`서버가 ${result.rejected}개를 받지 않았어요(계약에 없는 이름)`);
        return "sent";
      }
      if (result.status === 401) {
        setEventsAuthenticated(false);
        pause(AUTH_RETRY_MS);
        return "keep";
      }
      if (result.status === 429 || result.status >= 500) return failOnServer();
      warnDev(
        `${result.status} ${result.code ?? ""}: 다시 보내도 같은 결과라 이번 묶음은 버렸어요`,
      );
      return "drop";
    },
  };
}
