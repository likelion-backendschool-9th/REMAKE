// 실제 전송 어댑터(#332). 트래커 큐의 이벤트를 이벤트 배치 수집 — POST /api/v1/user/events로 보낸다.
// 한 번에 최대 50개(트래커가 자름), 202 { accepted, rejected }. platform·app_version·화면 코드는 공통 헤더로 간다(app/_api/fetch.ts).
// 트래킹은 화면을 막지 않는다: 실패해도 던지지 않고 keep(큐에 둠)·drop(버림)만 돌려준다.

import { api } from "@/api/client";
import { ApiError, isApiError } from "@/api/errors";
import { createApiFetch } from "@/api/fetch";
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

/** 보낸 결과. 응답이 없으면(네트워크·시간 초과) post가 ApiError를 던진다 */
type PostResult = { status: number; code: string | null; rejected: number };

export type PostEvents = (events: ClientEvent[], keepalive: boolean) => Promise<PostResult>;

// 뒤에서 도는 요청이라 로그인이 없을 때 로그인 화면으로 보내지 않는다. 액세스 만료면 refresh 한 번은 한다
const eventsFetch = createApiFetch(EVENTS_TIMEOUT_MS, { reportAuthFailure: false });

/** API 56 요청. 응답이 실패면 코드를 읽어 돌려주고, 네트워크·시간 초과는 ApiError를 그대로 던진다 */
const postEvents: PostEvents = async (events, keepalive) => {
  const { data, error, response } = await api.POST("/api/v1/user/events", {
    body: {
      events: events.map((event) => ({
        clientEventId: event.clientEventId,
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
 * - 202: sent. 서버가 모르는 이름이라 버린 수(rejected)는 개발 서버에서만 알린다.
 *   이미 받은 clientEventId(떠날 때 보낸 묶음을 다시 보냄)도 accepted로 세므로 sent다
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
        if (result.rejected > 0)
          warnDev(`서버가 ${result.rejected}개를 받지 않았어요(계약에 없는 이름)`);
        return "sent";
      }
      if (result.status === 401) {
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
