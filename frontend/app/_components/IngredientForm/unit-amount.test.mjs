import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

// 기존 빌드 도구로 TS와 경로 별칭을 읽는다. 별도 테스트 프레임워크는 필요하지 않다.
const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./unit-amount.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { afterUnitLookup, amountAfterUnitLookup, pickedUnitOf } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

test("OCR 미확정 수량은 이름·카테고리 변경 후 같은 단위를 받아도 0을 유지한다", () => {
  for (const unit of ["EA", "ML", "G", "BUNCH"]) {
    assert.equal(amountAfterUnitLookup(0, unit, false, "reset"), 0);
  }
});

test("OCR 확정 수량은 같은 단위를 조회하면 보존한다", () => {
  assert.equal(amountAfterUnitLookup(12, "EA", false, "reset"), 12);
  assert.equal(amountAfterUnitLookup(250, "ML", false, "reset"), 250);
});

test("OCR 단위가 바뀌면 기존 수량을 재사용하지 않는다", () => {
  assert.equal(amountAfterUnitLookup(3, "BUNCH", true, "reset"), 0);
  assert.equal(amountAfterUnitLookup(0, "ML", true, "reset"), 0);
});

test("영수증 재료 추가는 빈 수량을 단위 한 칸으로 채운다", () => {
  assert.equal(amountAfterUnitLookup(0, "EA", false, "fill"), 1);
  assert.equal(amountAfterUnitLookup(0, "ML", true, "fill"), 50);
  assert.equal(amountAfterUnitLookup(3, "BUNCH", true, "fill"), 3);
});

test("냉장고 재료 추가·수정은 빈 수량을 빈 채로 두고 쓴 수량은 그대로 둔다", () => {
  assert.equal(amountAfterUnitLookup(0, "EA", false, "keep"), 0);
  assert.equal(amountAfterUnitLookup(0, "ML", true, "keep"), 0);
  assert.equal(amountAfterUnitLookup(500, "G", true, "keep"), 500);
});

test("수량 시트에서 고른 단위가 재료명 변경으로 서버 단위로 돌아가면 쓴 숫자를 남기지 않는다", () => {
  assert.equal(amountAfterUnitLookup(250, "EA", false, "keep", true), 0);
  assert.equal(amountAfterUnitLookup(250, "EA", true, "reset", true), 0);
  assert.equal(amountAfterUnitLookup(250, "EA", false, "fill", true), 1);
});

test("칩으로 고른 단위는 사전에 없는 재료(DEFAULT)에서 개가 아닌 단위다", () => {
  assert.equal(pickedUnitOf({ unit: "ML", unitSource: "DEFAULT" }), "ML");
  assert.equal(pickedUnitOf({ unit: "EA", unitSource: "DEFAULT" }), null);
  assert.equal(pickedUnitOf({ unit: "ML", unitSource: "CATALOG" }), null);
  assert.equal(pickedUnitOf({ unit: "ML" }), null);
  assert.equal(pickedUnitOf({ unit: null, unitSource: "DEFAULT" }), null);
});

test("고른 단위 뒤에 카테고리를 골라도 여전히 사전에 없는 재료면 고른 단위와 수량을 둔다", () => {
  const defaultEa = { unit: "EA", unitSource: "DEFAULT" };
  for (const mode of ["keep", "reset", "fill"]) {
    assert.deepEqual(afterUnitLookup(250, "ML", "ML", defaultEa, mode), {
      unit: "ML",
      unitSource: "DEFAULT",
      amount: 250,
    });
  }
});

test("고른 단위가 다른 사전 단위로 바뀌면 숫자를 버리고, 같은 사전 단위면 둔다", () => {
  const catalogG = { unit: "G", unitSource: "CATALOG" };
  assert.equal(afterUnitLookup(250, "ML", "ML", catalogG, "keep").amount, 0);
  assert.equal(afterUnitLookup(250, "ML", "ML", catalogG, "reset").amount, 0);
  assert.equal(afterUnitLookup(250, "ML", "ML", catalogG, "fill").amount, 50);
  const catalogMl = { unit: "ML", unitSource: "CATALOG" };
  assert.deepEqual(afterUnitLookup(250, "ML", "ML", catalogMl, "reset"), {
    unit: "ML",
    unitSource: "CATALOG",
    amount: 250,
  });
});

test("고르지 않은 재료는 보이던 단위와 받은 단위를 비교한다", () => {
  assert.equal(
    afterUnitLookup(3, "EA", null, { unit: "G", unitSource: "CATALOG" }, "reset").amount,
    0,
  );
  assert.equal(
    afterUnitLookup(3, "EA", null, { unit: "EA", unitSource: "DEFAULT" }, "reset").amount,
    3,
  );
  assert.equal(
    afterUnitLookup(0, null, null, { unit: "G", unitSource: "CATALOG" }, "fill").amount,
    50,
  );
  assert.equal(
    afterUnitLookup(0, null, null, { unit: "G", unitSource: "CATALOG" }, "keep").amount,
    0,
  );
});
