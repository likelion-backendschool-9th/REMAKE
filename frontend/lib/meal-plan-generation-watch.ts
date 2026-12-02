// 식단표 생성 접수(API 38) 뒤 완료·실패 알림이 올 때까지 알림 요약을 자주 다시 받기 위한 표시(#480).
// 알림은 앱 안 알림뿐이고(기기 푸시 없음, domain-rules), 띠는 화면에 들어갈 때만 받아서 같은 화면에 있으면 완성 알림이 늦게 보였다.
// 화면을 옮기거나 새로고침해도 이어지게 sessionStorage에 둔다. 탭을 닫으면 사라진다.

const KEY = "remake.meal-plan.watch";
/** 오래 걸려도 이만큼만 기다린다(AI 재시도까지 넉넉히). 그 뒤에는 원래처럼 화면에 들어갈 때 받는다 */
const WATCH_MS = 10 * 60 * 1000;

/** until = 그만 기다릴 시각(ms). baseline = 생성 전 알림 요약(안 읽은 수|최근 문구). 이것과 달라지면 새 알림이 온 것이다 */
type Watch = { until: number; baseline: string | null };

const listeners = new Set<() => void>();
let cachedRaw: string | null = null;
let cachedWatch: Watch | null = null;

function read(): Watch | null {
  let raw: string | null = null;
  try {
    raw = sessionStorage.getItem(KEY);
  } catch {
    return null;
  }
  if (raw !== cachedRaw) {
    cachedRaw = raw;
    try {
      const parsed: unknown = raw ? JSON.parse(raw) : null;
      cachedWatch =
        typeof parsed === "object" &&
        parsed !== null &&
        "until" in parsed &&
        typeof parsed.until === "number"
          ? {
              until: parsed.until,
              baseline:
                "baseline" in parsed && typeof parsed.baseline === "string"
                  ? parsed.baseline
                  : null,
            }
          : null;
    } catch {
      cachedWatch = null;
    }
  }
  return cachedWatch && cachedWatch.until > Date.now() ? cachedWatch : null;
}

function write(watch: Watch | null) {
  try {
    if (watch) sessionStorage.setItem(KEY, JSON.stringify(watch));
    else sessionStorage.removeItem(KEY);
  } catch {
    // 저장하지 못하면 원래처럼 화면에 들어갈 때만 알림을 받는다
  }
  for (const listener of listeners) listener();
}

/** 지금 기다리는 중인지. 서버 렌더에서는 항상 아니다 */
export function getMealPlanWatch(): Watch | null {
  return typeof window === "undefined" ? null : read();
}

export function subscribeMealPlanWatch(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/**
 * 식단표 생성이 접수됐을 때 부른다. baseline에는 접수 직전에 받아 둔 알림 요약(noticeSignature)을 넘긴다.
 * 받아 둔 요약이 없으면 null을 넘기고, 그때는 알림 띠가 처음 받은 요약을 기준으로 삼는다
 */
export function startMealPlanWatch(baseline: string | null) {
  write({ until: Date.now() + WATCH_MS, baseline });
}

/** 생성 전 알림 요약을 기준으로 남긴다(이미 있으면 그대로) */
export function setMealPlanWatchBaseline(signature: string) {
  const current = read();
  if (!current || current.baseline !== null) return;
  write({ ...current, baseline: signature });
}

/** 새 알림이 왔거나 더 기다릴 필요가 없을 때 */
export function stopMealPlanWatch() {
  write(null);
}
