// 공통 이벤트 트래커(blueprint §11). 화면은 track()만 부르고, 서버로 보내는 일은 전송 어댑터(EventTransport)가 한다.
// 실제 전송(POST /api/v1/user/events, 202 처리, 재시도 제한)은 ./api-transport.ts이고, 공통 Provider가 setEventTransport로 끼운다.
// 트래킹은 어떤 경우에도 화면 동작을 막지 않는다: 오류는 삼키고, 보내지 못한 이벤트는 큐에 남긴다.

import { isApiError } from "@/lib/api/errors";
import { nowInKstIso } from "@/lib/dayjs";
import { env } from "@/lib/env";

import {
  CLIENT_EVENT_KEYS,
  type ClientEventName,
  type ClientEventProperties,
  isClientEventName,
} from "./catalog";
import { getClientPlatform, getCurrentScreen } from "./context";
import type { ScreenCode } from "./screens";
import { touchSession } from "./session";

/** API 56 요청 본문의 이벤트 하나. platform·app_version은 요청 헤더로 간다 */
export type ClientEvent = {
  name: ClientEventName;
  sessionId: string;
  screen: ScreenCode | null;
  properties: Record<string, string | number | boolean>;
  /** KST ISO 8601("2026-11-29T14:03:05+09:00"). 기기 시각이고 서버가 보정한다 */
  occurredAt: string;
};

/** interval: 주기, full: 큐가 50개 참, hidden: 화면 숨김·페이지 떠남, logout: 로그아웃 직전 */
export type FlushReason = "interval" | "full" | "hidden" | "logout";

/** sent: 보냄(큐에서 뺌), drop: 다시 보내도 소용없음(큐에서 뺌), keep: 큐에 두고 다음에 다시 */
export type SendResult = "sent" | "drop" | "keep";

/** 전송 어댑터. 실제 API 호출은 ./api-transport.ts(createApiTransport), MSW 모드는 ./mock-transport.ts */
export type EventTransport = {
  /** 지금 보낼 수 있는지. false면 큐에 그대로 둔다(예: 로그인 전. 수집 API는 로그인해야 받는다) */
  isReady?: () => boolean;
  /**
   * 수집 API가 로그인을 받아 준 적이 있는지. 떠날 때(keepalive) 큐를 먼저 빼도 되는지 판단한다.
   * false·없으면 로그인 전으로 보고 응답 확인 뒤에만 뺀다(소셜 로그인·로그인 전 새로고침 유실 방지)
   */
  isAuthenticated?: () => boolean;
  /**
   * 최대 50개를 보낸다. keepalive가 true면 페이지가 닫혀도 요청이 끝까지 가게 보낸다
   * (헤더가 필요하므로 sendBeacon 대신 fetch keepalive). 던지면 keep으로 본다.
   * 실패 횟수를 세어 몇 번 뒤 drop을 돌려주는 등 재시도 제한은 어댑터가 정한다.
   */
  send: (events: ClientEvent[], options: { keepalive: boolean }) => Promise<SendResult>;
};

/** 한 번에 보내는 최대 개수(API 56, 넘으면 EVENT_BATCH_TOO_LARGE) */
export const MAX_BATCH_SIZE = 50;
/** 주기적으로 내보내는 간격 */
export const FLUSH_INTERVAL_MS = 30_000;
/** 큐 최대 크기. 오래 못 보내면 오래된 것부터 버린다 */
const MAX_QUEUE_SIZE = 500;
/** 로그아웃 때 남은 큐를 비우려고 최대 몇 묶음까지 이어 보내는지 */
const MAX_LOGOUT_BATCHES = 10;
// 큐는 탭 저장소에 둔다. 소셜 로그인으로 다른 사이트에 다녀오거나 새로고침해도 로그인 전 이벤트가 남는다
const QUEUE_KEY = "remake.events.queue";
const APP_OPENED_KEY = "remake.events.opened";
/** 문자열 속성은 코드 모양만 보낸다(백엔드 SAFE_TOKEN과 비슷하게, "1-3" 같은 구간 값도 허용). 한글·공백·@ 같은 자유 입력은 버린다 */
const CODE_LIKE = /^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$/;

type QueuedEvent = { qid: string; event: ClientEvent };

let memoryQueue: QueuedEvent[] = [];
let lastQid = 0;
let transport: EventTransport | null = null;
let flushing: Promise<void> | null = null;
let lastViewedScreen: ScreenCode | null = null;
let appOpenedInMemory = false;
/**
 * 페이지를 떠나는 중인지(pagehide). 떠날 때 keepalive 요청이 AbortError로 끝나도 서버에는 저장됐을 수 있어
 * 큐에 되돌리면 다음 페이지가 같은 이벤트를 또 보낸다. bfcache로 돌아오면 pageshow에서 푼다
 */
let unloading = false;

function warnDev(message: string) {
  if (env.isDev) console.warn(`[events] ${message}`);
}

function isQueuedEvent(value: unknown): value is QueuedEvent {
  return (
    typeof value === "object" &&
    value !== null &&
    "qid" in value &&
    typeof value.qid === "string" &&
    "event" in value &&
    typeof value.event === "object" &&
    value.event !== null
  );
}

/** 탭 저장소에 쓰기를 실패한 적이 있으면(사생활 보호 모드·용량 초과) 그 뒤로는 메모리 큐를 쓴다 */
let storageFailed = false;

function loadQueue(): QueuedEvent[] {
  if (storageFailed) return memoryQueue;
  try {
    const raw = sessionStorage.getItem(QUEUE_KEY);
    if (raw === null) return [];
    const parsed: unknown = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter(isQueuedEvent) : [];
  } catch {
    storageFailed = true;
    return memoryQueue;
  }
}

function saveQueue(queue: QueuedEvent[]) {
  memoryQueue = queue;
  if (storageFailed) return;
  try {
    sessionStorage.setItem(QUEUE_KEY, JSON.stringify(queue));
  } catch {
    storageFailed = true;
  }
}

/**
 * 허용된 키만 남기고, 값은 숫자·참거짓·코드 모양 문자열만 남긴다. 빈 값(null·undefined)은 뺀다.
 * 이 이벤트에 허용된 키만 보므로 속성 수는 25개를 넘지 않는다
 */
function cleanProperties(
  name: ClientEventName,
  properties: object | undefined,
): Record<string, string | number | boolean> {
  const input = (properties ?? {}) as Record<string, unknown>;
  const allowed: readonly string[] = CLIENT_EVENT_KEYS[name];
  const clean: Record<string, string | number | boolean> = {};
  for (const key of allowed) {
    const value = input[key];
    if (value === undefined || value === null) continue;
    if (
      typeof value === "boolean" ||
      (typeof value === "number" && Number.isFinite(value)) ||
      (typeof value === "string" && CODE_LIKE.test(value))
    ) {
      clean[key] = value;
    } else {
      warnDev(`${name}.${key}: 코드·숫자·참거짓만 보낼 수 있어 뺐어요`);
    }
  }
  for (const key of Object.keys(input)) {
    if (!allowed.includes(key)) warnDev(`${name}.${key}: 계약에 없는 속성이라 뺐어요`);
  }
  return clean;
}

type TrackArgs<E extends ClientEventName> = [keyof ClientEventProperties[E]] extends [never]
  ? [properties?: ClientEventProperties[E]]
  : [properties: ClientEventProperties[E]];

/**
 * 프론트 이벤트를 큐에 넣는다. screen·sessionId·occurredAt은 여기서 붙인다.
 * 예: track("cart_viewed", { item_count: 3 })
 * 계약에 없는 이름·속성, 자유 입력처럼 보이는 문자열은 넣지 않는다. 실패해도 조용히 넘어간다
 */
export function track<E extends ClientEventName>(name: E, ...[properties]: TrackArgs<E>): void {
  if (typeof window === "undefined") return;
  try {
    if (!isClientEventName(name)) {
      warnDev(`${String(name)}: 프론트 이벤트 계약에 없는 이름이라 버렸어요`);
      return;
    }
    const event: ClientEvent = {
      name,
      sessionId: touchSession(),
      screen: getCurrentScreen(),
      properties: cleanProperties(name, properties),
      occurredAt: nowInKstIso(),
    };
    const queue = [...loadQueue(), { qid: `${Date.now()}-${++lastQid}`, event }];
    // 오래 못 보내 너무 쌓이면 오래된 것부터 버린다
    saveQueue(queue.slice(-MAX_QUEUE_SIZE));
    if (queue.length >= MAX_BATCH_SIZE) void flushEvents("full");
  } catch {
    // 트래킹 실패는 화면을 막지 않는다
  }
}

/** 전송 어댑터를 끼운다. null이면 보내지 않고 큐에만 모은다 */
export function setEventTransport(next: EventTransport | null) {
  transport = next;
}

async function sendBatch(current: EventTransport, keepalive: boolean): Promise<SendResult | null> {
  const batch = loadQueue().slice(0, MAX_BATCH_SIZE);
  if (batch.length === 0) return null;
  const sent = new Set(batch.map((item) => item.qid));
  // 로그인된 뒤에 떠날 때만 보내기 전에 큐에서 뺀다. 로그인 전에는 401이라 서버에 안 들어가는데 먼저 빼면
  // app_opened·screen_viewed·login_started가 사라지고, 로그인 뒤에는 AbortError로 되돌려 두면 중복이 난다
  let dropFirst = false;
  try {
    dropFirst = keepalive && (current.isAuthenticated?.() ?? false);
  } catch {
    dropFirst = false;
  }
  if (dropFirst) saveQueue(loadQueue().filter((item) => !sent.has(item.qid)));
  let result: SendResult;
  try {
    result = await current.send(
      batch.map((item) => item.event),
      { keepalive },
    );
  } catch {
    result = "keep";
  }
  if (dropFirst) {
    // 탭만 숨긴 실패는 되돌린다. 떠나는 중(AbortError인데 서버 저장됐을 수 있음)에는 되돌리지 않는다
    if (result === "keep" && !unloading) {
      saveQueue([...batch, ...loadQueue()].slice(-MAX_QUEUE_SIZE));
    }
    return result;
  }
  if (result !== "keep") {
    // 보내는 동안 새로 들어온 이벤트는 남기고, 보낸 묶음만 뺀다
    saveQueue(loadQueue().filter((item) => !sent.has(item.qid)));
  }
  return result;
}

async function flushOnce(reason: FlushReason) {
  const current = transport;
  if (!current) return;
  try {
    if (current.isReady && !current.isReady()) return;
  } catch {
    return;
  }
  // 화면이 닫힐 때는 한 묶음만(keepalive 요청 크기 제한), 로그아웃 때는 남은 큐를 다 보낸다
  const maxBatches = reason === "logout" ? MAX_LOGOUT_BATCHES : 1;
  for (let i = 0; i < maxBatches; i += 1) {
    const result = await sendBatch(current, reason === "hidden");
    if (result !== "sent") return;
  }
}

/**
 * 큐를 내보낸다. 이미 보내는 중이면 그 결과를 기다린다. 실패해도 던지지 않는다.
 * 로그아웃은 로그아웃 API를 부르기 전에 await flushEvents("logout")로 남은 이벤트를 먼저 보낸다
 */
export async function flushEvents(reason: FlushReason): Promise<void> {
  // 전송 어댑터가 없으면(서버 렌더링·끼우기 전) 큐에만 모은다
  if (typeof window === "undefined" || !transport) return;
  // 이미 보내는 중이면 끝날 때까지 기다린다. 로그아웃은 그 뒤에 남은 큐를 마저 보낸다
  if (flushing) {
    await flushing;
    if (reason !== "logout") return;
  }
  flushing ??= flushOnce(reason)
    .catch(() => {})
    .finally(() => {
      flushing = null;
    });
  await flushing;
}

/**
 * screen_viewed(E02). 공통 훅(주소가 바뀔 때, useScreen으로 모달·시트가 열릴 때)만 부른다. 화면에서 직접 부르지 않는다.
 * previous_screen은 바로 전에 본 화면 코드다
 */
export function trackScreenView(screen: ScreenCode) {
  track("screen_viewed", {
    screen_name: screen,
    ...(lastViewedScreen && { previous_screen: lastViewedScreen }),
  });
  lastViewedScreen = screen;
}

function wasAppOpened(): boolean {
  try {
    if (sessionStorage.getItem(APP_OPENED_KEY) === "1") return true;
    sessionStorage.setItem(APP_OPENED_KEY, "1");
    return false;
  } catch {
    if (appOpenedInMemory) return true;
    appOpenedInMemory = true;
    return false;
  }
}

/**
 * 어디서 들어왔는지. 다른 사이트의 링크면 link, 그 밖(주소 직접·홈 화면 아이콘·TWA·알림)은 direct.
 * shortcut은 매니페스트 바로가기(shortcuts)가 생기면 구분한다(지금은 없음)
 */
function entrySource(): "direct" | "link" {
  const referrer = document.referrer;
  if (!referrer || referrer.startsWith("android-app://")) return "direct";
  try {
    return new URL(referrer).origin === window.location.origin ? "direct" : "link";
  } catch {
    return "direct";
  }
}

/**
 * app_opened(E01). 탭마다 한 번만 보낸다. 새로고침이나 소셜 로그인에서 돌아오는 것은 다시 연 것으로 세지 않는다.
 * 앱(TWA·PWA)을 새로 켜면 새 탭이라 다시 보낸다
 */
export function trackAppOpened() {
  try {
    if (wasAppOpened()) return;
    track("app_opened", {
      entry_source: entrySource(),
      is_standalone: getClientPlatform() !== "WEB",
    });
  } catch {
    // 트래킹 실패는 화면을 막지 않는다
  }
}

/**
 * error_shown(E03). 화면에 오류(토스트·오류 화면)를 보였을 때 부른다.
 * ApiError면 code·status를 쓰고, 오류 code 문자열(화면에서 미리 막은 경우, 예: "PAST_DATE_NOT_ALLOWED")도 받는다.
 * 그 밖의 오류는 INTERNAL_ERROR로 남긴다. 예: trackErrorShown(error)
 */
export function trackErrorShown(error: unknown) {
  const screen = getCurrentScreen();
  const errorCode = isApiError(error)
    ? error.code
    : typeof error === "string"
      ? error
      : "INTERNAL_ERROR";
  track("error_shown", {
    error_code: errorCode,
    ...(isApiError(error) && error.status !== null && { http_status: error.status }),
    ...(screen && { screen_name: screen }),
  });
}

/**
 * 앱 전체 수집을 시작한다(공통 Provider에서 한 번). app_opened를 보내고,
 * 30초마다·화면이 숨겨질 때·페이지를 떠날 때 큐를 내보낸다. 돌려준 함수로 멈춘다
 */
export function startEventTracking(): () => void {
  trackAppOpened();
  const onVisibilityChange = () => {
    if (document.visibilityState === "hidden") void flushEvents("hidden");
  };
  const onPageHide = () => {
    unloading = true;
    void flushEvents("hidden");
  };
  // bfcache에서 살아나면 pagehide 때 켠 unloading을 풀어, 이후 탭 숨김 실패는 다시 되돌릴 수 있게 한다
  const onPageShow = (event: PageTransitionEvent) => {
    if (event.persisted) unloading = false;
  };
  document.addEventListener("visibilitychange", onVisibilityChange);
  window.addEventListener("pagehide", onPageHide);
  window.addEventListener("pageshow", onPageShow);
  const timer = window.setInterval(() => void flushEvents("interval"), FLUSH_INTERVAL_MS);
  return () => {
    document.removeEventListener("visibilitychange", onVisibilityChange);
    window.removeEventListener("pagehide", onPageHide);
    window.removeEventListener("pageshow", onPageShow);
    window.clearInterval(timer);
  };
}
