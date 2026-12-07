import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./cart.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../../../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { formatCartAmount, groupCartItems } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);
const exact = {
  id: 1,
  recipeTitle: "무침",
  name: "고춧가루",
  categoryCode: "SEASONING",
  amount: 5,
  unit: "G",
};
const estimated = { ...exact, id: 2, recipeTitle: "조림", amount: 7.5, approximate: true };

test("정확한 행과 근사 행의 합계는 근사이며 각 행은 원래 표시를 유지한다", () => {
  for (const items of [
    [exact, estimated],
    [estimated, exact],
  ]) {
    const [group] = groupCartItems(items);
    assert.equal(formatCartAmount(group), "약 12.5g");
    assert.equal(formatCartAmount(exact), "5g");
    assert.equal(formatCartAmount(estimated), "약 7.5g");
  }
});

test("근사 행을 이동·삭제한 뒤 남은 합계와 단위가 다른 묶음은 근사로 표시하지 않는다", () => {
  const items = [exact, estimated, { ...exact, id: 3, amount: 15, unit: "ML" }];
  const remaining = groupCartItems(items.filter((item) => item.id !== estimated.id));
  assert.deepEqual(remaining.map(formatCartAmount), ["5g", "15ml"]);
  assert.equal(formatCartAmount(groupCartItems([{ ...estimated, approximate: false }])[0]), "7.5g");
});

test("수량이 없는 행은 기존 약간 표기를 유지하고 소수 합계는 3자리로 정리한다", () => {
  assert.equal(formatCartAmount({ ...estimated, amount: null, unit: "TO_TASTE" }), "약간");
  const [group] = groupCartItems([
    { ...exact, amount: 0.1 },
    { ...estimated, amount: 0.2 },
  ]);
  assert.equal(formatCartAmount(group), "약 0.3g");
});
