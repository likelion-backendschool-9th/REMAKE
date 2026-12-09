import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  stdin: {
    contents: 'export * from "./scan"; export * from "@/lib/ingredient-form";',
    resolveDir: fileURLToPath(new URL(".", import.meta.url)),
  },
  bundle: true,
  platform: "node",
  format: "cjs",
  write: false,
});
const bundled = { exports: {} };
new Function("require", "module", "exports", outputFiles[0].text)(
  createRequire(import.meta.url),
  bundled,
  bundled.exports,
);
const api = bundled.exports;
const item = {
  name: "우유",
  categoryCode: "DAIRY_EGG",
  storage: "FRIDGE",
  amount: 1,
  unit: "PACK",
  price: 3000,
  expirationDate: "2026-12-15",
};
const response = (purchasedOn, expirationDate) => ({
  storeName: "테스트마트",
  purchasedOn,
  items: [{ ...item, expirationDate }],
});

for (const purchasedOn of [null, "2026-12-09"]) {
  for (const expirationDate of [null, undefined, "", "invalid", "2026-02-30", "2026-13-01"]) {
    test(`구매일 ${purchasedOn} / 소비기한 ${expirationDate}: 표시·수정·저장 경로`, () => {
      const result = api.scanResponseToResult(response(purchasedOn, expirationDate));
      const scanned = result.items[0];
      assert.equal(scanned.expirationDate, null);
      assert.equal(api.getExpiry(scanned.expirationDate, "2026-12-09").text, "소비기한 확인 필요");
      const detail = api.scanItemToDetail(scanned, 0);
      assert.ok(api.describeIngredient(detail).includes("소비기한 확인 필요"));
      const draft = api.toDraft(detail);
      assert.equal(draft.expirationDate, null);
      assert.equal(api.isDraftComplete(draft), false);
      assert.equal(api.toReceiptPayload(result), null);
      assert.equal(api.draftToScanItem({ ...draft, expirationDate: "2026-02-30" }), null);
      const edited = api.draftToScanItem({ ...draft, expirationDate: "2026-12-16" });
      const saved = { ...result, items: [edited] };
      assert.equal(api.getExpiry(edited.expirationDate, "2026-12-09").text, "D-7");
      assert.equal(api.toReceiptPayload(saved) !== null, purchasedOn !== null);
      const completed = api.applyScanInfoEdit(saved, {
        purchasedOn: "2026-12-09",
        purchasedTime: null,
      });
      assert.equal(api.toReceiptPayload(completed).items[0].expirationDate, "2026-12-16");
    });
  }
  test(`구매일 ${purchasedOn} / 정상 소비기한 유지`, () => {
    const result = api.scanResponseToResult(response(purchasedOn, item.expirationDate));
    assert.equal(result.items[0].expirationDate, item.expirationDate);
    assert.equal(api.getExpiry(item.expirationDate, "2026-12-09").text, "D-6");
    assert.equal(api.toReceiptPayload(result) !== null, purchasedOn !== null);
  });
}

test("비정상 응답은 매핑 전에도 날짜 표시와 수정 초기화를 중단시키지 않는다", () => {
  for (const date of [null, undefined, "", "invalid", "2026-02-30"]) {
    assert.equal(api.getExpiry(date, "2026-12-09").text, "소비기한 확인 필요");
    assert.equal(api.formatExpiry(date), "소비기한 확인 필요");
    assert.equal(api.toDraft({ ...item, expirationDate: date }).expirationDate, null);
    assert.equal(api.isDraftComplete({ ...item, expirationDate: date }), false);
  }
});

test("정상 D-day 경계를 유지한다", () => {
  assert.equal(api.getExpiry("2026-12-08", "2026-12-09").text, "폐기-1");
  assert.equal(api.getExpiry("2026-12-09", "2026-12-09").text, "D-DAY");
  assert.equal(api.getExpiry("2026-12-12", "2026-12-09").status, "SOON");
  assert.equal(api.getExpiry("2026-12-13", "2026-12-09").status, "OK");
});

const categories = [
  { code: "SEASONING", defaultShelfLifeDays: 180 },
  { code: "MEAT", defaultShelfLifeDays: 3 },
];
function undatedReceipt() {
  return api.scanResponseToResult({
    storeName: "알뜰마트",
    purchasedOn: null,
    items: [
      { ...item, name: "간장", categoryCode: "SEASONING", expirationDate: "2027-06-07" },
      { ...item, name: "돼지고기", categoryCode: "MEAT", expirationDate: "2026-12-12" },
      { ...item, name: "삼겹살", categoryCode: "MEAT", expirationDate: "2026-12-12" },
    ],
  });
}

test("구매일을 오늘로 입력하면 추정 날짜와 D-day가 그대로다", () => {
  const result = undatedReceipt();
  const next = api.applyScanInfoEdit(
    result,
    { purchasedOn: "2026-12-09", purchasedTime: "12:12" },
    categories,
  );
  assert.deepEqual(
    next.items.map((x) => x.expirationDate),
    result.items.map((x) => x.expirationDate),
  );
  assert.equal(api.getExpiry(next.items[1].expirationDate, "2026-12-09").text, "D-3");
});

test("누락 구매일 입력과 반복 변경은 서버의 카테고리 보관 기간으로 다시 추정한다", () => {
  const result = undatedReceipt();
  const next = api.applyScanInfoEdit(
    result,
    { purchasedOn: "2026-12-07", purchasedTime: null },
    categories,
  );
  assert.deepEqual(
    next.items.map((x) => x.expirationDate),
    ["2027-06-05", "2026-12-10", "2026-12-10"],
  );
  assert.equal(api.getExpiry(next.items[1].expirationDate, "2026-12-09").text, "D-1");
  const earlier = api.applyScanInfoEdit(
    next,
    { purchasedOn: "2026-12-01", purchasedTime: null },
    categories,
  );
  assert.equal(earlier.items[1].expirationDate, "2026-12-04");
  assert.equal(api.getExpiry(earlier.items[1].expirationDate, "2026-12-09").text, "폐기-5");
  assert.equal(api.toReceiptPayload(earlier).items[1].expirationDate, "2026-12-04");
  assert.equal(result.items[1].expirationDate, "2026-12-12");
});

test("소비기한 직접 수정·직접 추가는 보존하고 수량만 수정한 품목은 재추정한다", () => {
  const result = undatedReceipt();
  result.items[0] = api.applyScanItemEdit(result.items[0], {
    ...result.items[0],
    expirationDate: "2027-12-01",
  });
  result.items[0] = api.applyScanItemEdit(result.items[0], { ...result.items[0], price: 4000 });
  result.items[1] = api.applyScanItemEdit(result.items[1], { ...result.items[1], amount: 600 });
  result.items.push({ ...item, expirationDate: "2026-12-20", expirationDateOverridden: true });
  const next = api.applyScanInfoEdit(
    result,
    { purchasedOn: "2026-12-07", purchasedTime: null },
    categories,
  );
  assert.deepEqual(
    next.items.map((x) => x.expirationDate),
    ["2027-12-01", "2026-12-10", "2026-12-10", "2026-12-20"],
  );
  const payload = api.toReceiptPayload(next);
  assert.ok(payload);
  assert.equal("expirationDateOverridden" in payload.items[0], false);
});

test("매장명·시각만 고치면 날짜를 재계산하지 않고 정책 조회 실패는 숨기지 않는다", () => {
  const result = undatedReceipt();
  const named = api.applyScanInfoEdit(result, { storeName: "수정 마트" });
  assert.equal(named.items, result.items);
  const dated = api.applyScanInfoEdit(
    result,
    { purchasedOn: "2026-12-09", purchasedTime: null },
    categories,
  );
  const timed = api.applyScanInfoEdit(dated, { purchasedOn: "2026-12-09", purchasedTime: "14:30" });
  assert.equal(timed.items, dated.items);
  assert.throws(
    () => api.applyScanInfoEdit(result, { purchasedOn: "2026-12-07", purchasedTime: null }),
    {
      name: "ReceiptExpiryEstimationError",
      message: "소비기한을 다시 계산하지 못했어요. 잠시 후 다시 시도해 주세요",
    },
  );
});
