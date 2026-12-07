import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./ingredients.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { FRIDGE_UNITS, getConsumeStep, SEASONING_CONSUME_STEP } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

test("양념(SEASONING) 카테고리의 g·ml만 5 단위로 조절한다", () => {
  assert.equal(getConsumeStep("G", "SEASONING"), SEASONING_CONSUME_STEP);
  assert.equal(getConsumeStep("ML", "SEASONING"), SEASONING_CONSUME_STEP);
  assert.equal(getConsumeStep("KG", "SEASONING"), FRIDGE_UNITS.KG.step);
  assert.equal(getConsumeStep("L", "SEASONING"), FRIDGE_UNITS.L.step);
  for (const unit of ["EA", "PACK", "BUNCH", "PIECE", "SHEET"]) {
    assert.equal(getConsumeStep(unit, "SEASONING"), FRIDGE_UNITS[unit].step, unit);
  }
});

test("양념이 아닌 카테고리와 카테고리 미지정은 기존 단위별 기본 간격을 유지한다", () => {
  for (const category of ["VEGETABLE", "MEAT", "DAIRY_EGG", "BEVERAGE", "ETC", undefined]) {
    assert.equal(getConsumeStep("G", category), 50, String(category));
    assert.equal(getConsumeStep("ML", category), 50, String(category));
    assert.equal(getConsumeStep("KG", category), 0.5, String(category));
    assert.equal(getConsumeStep("L", category), 0.5, String(category));
    assert.equal(getConsumeStep("EA", category), 1, String(category));
  }
});
