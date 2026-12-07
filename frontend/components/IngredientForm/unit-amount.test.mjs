import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

// 기존 빌드 도구로 TS와 경로 별칭을 읽는다. 별도 테스트 프레임워크는 필요하지 않다.
const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./unit-amount.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { amountAfterUnitLookup } = await import(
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
