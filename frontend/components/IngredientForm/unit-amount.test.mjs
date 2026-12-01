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
    assert.equal(amountAfterUnitLookup(0, unit, false, true), 0);
  }
});

test("OCR 확정 수량은 같은 단위를 조회하면 보존한다", () => {
  assert.equal(amountAfterUnitLookup(12, "EA", false, true), 12);
  assert.equal(amountAfterUnitLookup(250, "ML", false, true), 250);
});

test("OCR 단위가 바뀌면 기존 수량을 재사용하지 않는다", () => {
  assert.equal(amountAfterUnitLookup(3, "BUNCH", true, true), 0);
  assert.equal(amountAfterUnitLookup(0, "ML", true, true), 0);
});

test("일반 재료 폼은 빈 수량에 기존 스테퍼 기본값을 사용한다", () => {
  assert.equal(amountAfterUnitLookup(0, "EA", false, false), 1);
  assert.equal(amountAfterUnitLookup(0, "ML", true, false), 50);
  assert.equal(amountAfterUnitLookup(3, "BUNCH", true, false), 3);
});
