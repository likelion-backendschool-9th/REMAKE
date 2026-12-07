// 식단표 생성 접수(API 38) 뒤 완료·실패 알림이 올 때까지 알림 요약을 자주 다시 받기 위한 표시(#480).
// 알림은 앱 안 알림뿐이고(기기 푸시 없음, domain-rules), 띠는 화면에 들어갈 때만 받아서 같은 화면에 있으면 완성 알림이 늦게 보였다.
// 화면을 옮기거나 새로고침해도 이어지게 sessionStorage에 둔다. 탭을 닫으면 사라진다.
// 로그아웃·로그인 풀림 때는 stopMealPlanWatch로 지운다(공용 기기에서 다른 계정 토스트가 뜨지 않게).

const KEY = "remake.meal-plan.watch";
/** 오래 걸려도 이만큼만 기다린다(AI 재시도까지 넉넉히). 그 뒤에는 원래처럼 화면에 들어갈 때 받는다 */
const WATCH_MS = 10 * 60 * 1000;

/**
 * mealPlanId = 접수한 식단표 id(API 38). 완성·실패 알림의 latestMealPlanId와 맞춰 결과를 판정한다.
 * seenLatestId = 마지막으로 본 알림 id. 이보다 새 id가 오고 type이 결과일 때만 토스트를 띄운다(unread만 바뀐 경우 제외).
 */
export type MealPlanWatch = {
  until: number;
  mealPlanId: number;
  seenLatestId: number | null;
};

const listeners = new Set<() => void>();
let cachedRaw: string | null = null;
let cachedWatch: MealPlanWatch | null = null;

function read(): MealPlanWatch | null {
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
        typeof parsed.until === "number" &&
        "mealPlanId" in parsed &&
        typeof parsed.mealPlanId === "number"
          ? {
              until: parsed.until,
              mealPlanId: parsed.mealPlanId,
              seenLatestId:
                "seenLatestId" in parsed && typeof parsed.seenLatestId === "number"
                  ? parsed.seenLatestId
                  : null,
            }
          : null;
    } catch {
      cachedWatch = null;
    }
  }
  return cachedWatch && cachedWatch.until > Date.now() ? cachedWatch : null;
}

function write(watch: MealPlanWatch | null) {
  try {
    if (watch) sessionStorage.setItem(KEY, JSON.stringify(watch));
    else sessionStorage.removeItem(KEY);
  } catch {
    // 저장하지 못하면 원래처럼 화면에 들어갈 때만 알림을 받는다
  }
  cachedRaw = watch ? JSON.stringify(watch) : null;
  cachedWatch = watch;
  for (const listener of listeners) listener();
}

/** 지금 기다리는 중인지. 서버 렌더에서는 항상 아니다 */
export function getMealPlanWatch(): MealPlanWatch | null {
  return typeof window === "undefined" ? null : read();
}

export function subscribeMealPlanWatch(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/**
 * 식단표 생성이 접수됐을 때 부른다.
 * seenLatestId에는 접수 직전 요약의 latestId를 넘긴다(없으면 null → 첫 폴링에서 기준을 잡음).
 */
export function startMealPlanWatch(mealPlanId: number, seenLatestId: number | null) {
  write({ until: Date.now() + WATCH_MS, mealPlanId, seenLatestId });
}

/** 폴링 중 무관한 새 알림이 오면 그 id를 기준으로 남긴다(감시는 유지) */
export function setMealPlanWatchSeenLatestId(latestId: number) {
  const current = read();
  if (!current) return;
  write({ ...current, seenLatestId: latestId });
}

/** 결과가 왔거나 더 기다릴 필요가 없을 때. 로그아웃·로그인 풀림에서도 부른다 */
export function stopMealPlanWatch() {
  write(null);
}
