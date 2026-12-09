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
const { kstWeekStart, msUntilNextKstWeek, weekStartDate } = await import(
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
