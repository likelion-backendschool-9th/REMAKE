import "dayjs/locale/ko";

import dayjs from "dayjs";
import isoWeek from "dayjs/plugin/isoWeek";
import relativeTime from "dayjs/plugin/relativeTime";

dayjs.extend(relativeTime);
dayjs.extend(isoWeek);
dayjs.locale("ko");

export { dayjs };

/** API 날짜 전용 값. dayjs가 2월 30일 등을 다음 달로 보정하는 것도 거절한다. */
export function isDateOnly(value: unknown): value is string {
  return (
    typeof value === "string" &&
    /^\d{4}-\d{2}-\d{2}$/.test(value) &&
    dayjs(value).isValid() &&
    dayjs(value).format("YYYY-MM-DD") === value
  );
}

/**
 * 오늘 날짜 "2026-11-25"를 KST로. 기기 시간대가 달라도 서버(KST)와 같은 날로 센다.
 * 화면에서 "오늘"(월 고르기, 미래 날짜 막기, D-N 계산)을 정할 때는 dayjs() 대신 이것을 쓴다
 */
export function todayInKst(now: Date = new Date()): string {
  // en-CA 형식이 YYYY-MM-DD
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" }).format(now);
}

const KST_OFFSET_MS = 9 * 60 * 60 * 1000;

/**
 * 지금 시각을 KST ISO 8601("2026-11-29T14:03:05+09:00")로. API가 시각을 주고받는 모양과 같다.
 * 이벤트 발생 시각(occurredAt)에 쓴다. 한국은 서머타임이 없어 +9시간을 그대로 더한다
 */
export function nowInKstIso(now: Date = new Date()): string {
  return `${new Date(now.getTime() + KST_OFFSET_MS).toISOString().slice(0, 19)}+09:00`;
}
