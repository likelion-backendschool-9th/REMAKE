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
