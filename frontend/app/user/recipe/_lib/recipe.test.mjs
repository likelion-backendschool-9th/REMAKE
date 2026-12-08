import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./recipe.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { formatRecipeAmount } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

test("레시피 재료도 1000 이상인 정수 g·ml만 kg·L로 보인다(#689)", () => {
  assert.equal(formatRecipeAmount(999, "G"), "999g");
  assert.equal(formatRecipeAmount(1000, "ML"), "1L");
  assert.equal(formatRecipeAmount(1500, "G"), "1.5kg");
  assert.equal(formatRecipeAmount(1000.5, "G"), "1000.5g");
});

test("분수·약간·꼬집과 처음부터 kg·L인 값은 그대로 보인다(#689)", () => {
  assert.equal(formatRecipeAmount(0.5, "TBSP"), "1/2큰술");
  assert.equal(formatRecipeAmount(null, "TO_TASTE"), "약간");
  assert.equal(formatRecipeAmount(1, "PINCH"), "1꼬집");
  assert.equal(formatRecipeAmount(1.5, "KG"), "1.5kg");
  assert.equal(formatRecipeAmount(2, "L"), "2L");
});
