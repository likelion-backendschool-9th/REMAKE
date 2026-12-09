// 공유 레시피 랭킹의 "이번 주"(KST 월요일 00시 ~ 다음 월요일 00시, domain-rules 7).
// 서버와 같은 주를 세도록 기기 시간대와 관계없이 KST로 계산한다. 한국은 서머타임이 없어 +9시간을 그대로 더한다.

const KST_OFFSET_MS = 9 * 60 * 60 * 1000;
const DAY_MS = 24 * 60 * 60 * 1000;
const WEEK_MS = 7 * DAY_MS;

/** 지금이 속한 KST 주의 월요일 0시를 UTC 밀리초로. */
function kstWeekStartMs(now: Date): number {
  const kst = new Date(now.getTime() + KST_OFFSET_MS);
  const daysSinceMonday = (kst.getUTCDay() + 6) % 7;
  const kstMidnight = Date.UTC(kst.getUTCFullYear(), kst.getUTCMonth(), kst.getUTCDate());
  return kstMidnight - daysSinceMonday * DAY_MS - KST_OFFSET_MS;
}

/** 지금이 속한 KST 주의 월요일 날짜("2026-12-07"). 쿼리 키와 서버 weekStart 비교에 쓴다. */
export function kstWeekStart(now: Date = new Date()): string {
  return new Date(kstWeekStartMs(now) + KST_OFFSET_MS).toISOString().slice(0, 10);
}

/** 다음 KST 월요일 0시까지 남은 밀리초(1 이상). */
export function msUntilNextKstWeek(now: Date = new Date()): number {
  return Math.max(1, kstWeekStartMs(now) + WEEK_MS - now.getTime());
}

/** 서버 weekStart("2026-12-07T00:00:00", 오프셋 유무 무관)를 kstWeekStart와 같은 날짜 모양으로. */
export function weekStartDate(weekStart: string): string {
  return weekStart.slice(0, 10);
}

type RecheckTimers = {
  setTimeout: (callback: () => void, ms: number) => unknown;
  clearTimeout: (handle: unknown) => void;
};

/**
 * 서버가 아직 지난 주(weekStart)를 돌려준 쿼리 키를 delayMs 뒤 한 번 다시 받도록 예약한다(기기 시계가 서버보다 빠른 월요일 0시 직후).
 * - 키(정렬·검색·주)마다 따로 센다. 한 키에서 다시 받았어도 다른 키는 따로 예약한다.
 * - 타이머가 실제로 돌았을 때만 끝난 것으로 적는다. 그 전에 검색·정렬 변경 등으로 정리되면 끝난 것으로 치지 않아 다음에 다시 예약한다.
 * - 한 키에서는 한 번만 다시 받아 시계가 크게 틀린 기기에서 반복 요청하지 않는다.
 * 예약했으면 정리 함수를, 할 일이 없으면 undefined를 돌려준다.
 */
export function scheduleServerWeekRecheck(
  done: Set<string>,
  target: { key: string; week: string | null; serverWeek: string | undefined },
  refetch: () => void,
  delayMs: number,
  timers: RecheckTimers = {
    setTimeout: (callback, ms) => globalThis.setTimeout(callback, ms),
    clearTimeout: (handle) => globalThis.clearTimeout(handle as ReturnType<typeof setTimeout>),
  },
): (() => void) | undefined {
  const { key, week, serverWeek } = target;
  if (!week || !serverWeek || serverWeek >= week || done.has(key)) return undefined;
  const handle = timers.setTimeout(() => {
    done.add(key);
    refetch();
  }, delayMs);
  return () => timers.clearTimeout(handle);
}
