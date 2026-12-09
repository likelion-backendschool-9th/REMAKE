import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./kst-week.ts", import.meta.url))],
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { kstWeekStart, msUntilNextKstWeek, scheduleServerWeekRecheck, weekStartDate } = await import(
  `data:text/javascript,${encodeURIComponent(outputFiles[0].text)}`
);

test("KST 월요일 0시 직전·직후로 주가 바뀐다", () => {
  // 2026-12-13(일) 23:59:59 KST = 14:59:59Z
  assert.equal(kstWeekStart(new Date("2026-12-13T14:59:59Z")), "2026-12-07");
  // 2026-12-14(월) 00:00:00 KST = 2026-12-13T15:00:00Z
  assert.equal(kstWeekStart(new Date("2026-12-13T15:00:00Z")), "2026-12-14");
});

test("UTC로는 일요일이어도 KST 월요일이면 새 주다", () => {
  assert.equal(kstWeekStart(new Date("2026-12-13T20:00:00Z")), "2026-12-14");
});

test("다음 KST 월요일 0시까지 남은 시간", () => {
  assert.equal(msUntilNextKstWeek(new Date("2026-12-13T14:59:59Z")), 1000);
  assert.equal(msUntilNextKstWeek(new Date("2026-12-13T15:00:00Z")), 7 * 24 * 60 * 60 * 1000);
});

test("서버 weekStart는 오프셋과 관계없이 날짜로 비교한다", () => {
  assert.equal(weekStartDate("2026-12-07T00:00:00"), "2026-12-07");
  assert.equal(weekStartDate("2026-12-07T00:00:00+09:00"), "2026-12-07");
});

/** 손으로 돌리는 타이머. run()이 예약된 콜백을 실행한다 */
function fakeTimers() {
  const pending = new Map();
  let next = 0;
  return {
    pending,
    timers: {
      setTimeout: (callback) => {
        next += 1;
        pending.set(next, callback);
        return next;
      },
      clearTimeout: (handle) => pending.delete(handle),
    },
    run() {
      const callbacks = [...pending.values()];
      pending.clear();
      callbacks.forEach((callback) => callback());
    },
  };
}

const NEW_WEEK = "2026-12-14";
const OLD_WEEK = "2026-12-07";

test("서버가 이전 주를 주면 예약하고, 타이머가 돌 때만 끝난 것으로 적는다", () => {
  const done = new Set();
  const { pending, timers, run } = fakeTimers();
  let refetched = 0;
  const target = { key: "popular:", week: NEW_WEEK, serverWeek: OLD_WEEK };
  scheduleServerWeekRecheck(done, target, () => (refetched += 1), 30_000, timers);
  assert.equal(pending.size, 1);
  assert.equal(done.size, 0);
  run();
  assert.equal(refetched, 1);
  assert.ok(done.has("popular:"));
  // 다시 받아도 이전 주면 같은 키는 더 예약하지 않는다
  assert.equal(
    scheduleServerWeekRecheck(done, target, () => {}, 30_000, timers),
    undefined,
  );
});

test("예약 뒤 검색·정렬 변경으로 취소되면 새 키도, 원래 키도 다시 예약한다 (PR #745 리뷰)", () => {
  const done = new Set();
  const { pending, timers, run } = fakeTimers();
  let refetched = 0;
  const cleanup = scheduleServerWeekRecheck(
    done,
    { key: "popular:", week: NEW_WEEK, serverWeek: OLD_WEEK },
    () => (refetched += 1),
    30_000,
    timers,
  );
  // 30초 안에 검색을 바꿔 effect 정리
  cleanup();
  assert.equal(pending.size, 0);
  assert.equal(done.size, 0);
  // 새 키도 이전 주 응답 → 예약된다
  scheduleServerWeekRecheck(
    done,
    { key: "popular:김치", week: NEW_WEEK, serverWeek: OLD_WEEK },
    () => (refetched += 1),
    30_000,
    timers,
  );
  assert.equal(pending.size, 1);
  run();
  assert.equal(refetched, 1);
  // 원래 키로 돌아와도 끝나지 않았으므로 다시 예약된다
  assert.notEqual(
    scheduleServerWeekRecheck(
      done,
      { key: "popular:", week: NEW_WEEK, serverWeek: OLD_WEEK },
      () => {},
      30_000,
      timers,
    ),
    undefined,
  );
});

test("한 키에서 끝나도 같은 주의 다른 키는 따로 예약한다", () => {
  const done = new Set(["popular:"]);
  const { pending, timers } = fakeTimers();
  scheduleServerWeekRecheck(
    done,
    { key: "latest:", week: NEW_WEEK, serverWeek: OLD_WEEK },
    () => {},
    30_000,
    timers,
  );
  assert.equal(pending.size, 1);
});

test("서버 주가 같거나, 값이 없거나(구 BE), 브라우저 주를 모르면 예약하지 않는다", () => {
  const { pending, timers } = fakeTimers();
  for (const target of [
    { key: "a", week: NEW_WEEK, serverWeek: NEW_WEEK },
    { key: "b", week: NEW_WEEK, serverWeek: undefined },
    { key: "c", week: null, serverWeek: OLD_WEEK },
    { key: "d", week: OLD_WEEK, serverWeek: NEW_WEEK },
  ]) {
    assert.equal(
      scheduleServerWeekRecheck(new Set(), target, () => {}, 30_000, timers),
      undefined,
    );
  }
  assert.equal(pending.size, 0);
});
