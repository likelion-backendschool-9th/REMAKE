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
