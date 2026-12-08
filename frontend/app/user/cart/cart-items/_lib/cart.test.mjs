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

test("1000 이상인 정수 g·ml만 kg·L로 보이고 소수·KG·L 값은 그대로 둔다(#689)", () => {
  const show = (amount, unit) => formatCartAmount({ amount, unit });
  assert.equal(show(999, "G"), "999g");
  assert.equal(show(1000, "G"), "1kg");
  assert.equal(show(1050, "ML"), "1.05L");
  assert.equal(show(1000.5, "ML"), "1000.5ml");
  assert.equal(show(1.5, "KG"), "1.5kg");
  assert.equal(show(2, "L"), "2L");
  assert.equal(show(1500, "EA"), "1500개");
});

test("근사 표기를 유지하고 총량과 레시피별 양은 각자 환산한다(#689)", () => {
  const half = { ...exact, amount: 750, approximate: true };
  const items = [half, { ...half, id: 2, recipeTitle: "조림", approximate: false }];
  const [group] = groupCartItems(items);
  assert.equal(formatCartAmount(group), "약 1.5kg");
  assert.deepEqual(group.items.map(formatCartAmount), ["약 750g", "750g"]);
  // 하나를 냉장고로 옮기면 남은 총량은 다시 g로 보인다
  const [left] = groupCartItems(items.filter((item) => item.id !== 1));
  assert.equal(formatCartAmount(left), "750g");
  // 원래 수량·단위는 바꾸지 않는다
  assert.equal(group.amount, 1500);
  assert.equal(group.unit, "G");
  assert.deepEqual(
    items.map(({ id, amount, unit }) => [id, amount, unit]),
    [
      [1, 750, "G"],
      [2, 750, "G"],
    ],
  );
});

test("표시가 같아져도 1000g 행과 1kg 행은 따로 묶는다(#689)", () => {
  const groups = groupCartItems([
    { ...exact, amount: 1000 },
    { ...exact, id: 2, amount: 1, unit: "KG" },
  ]);
  assert.equal(groups.length, 2);
  assert.deepEqual(groups.map(formatCartAmount), ["1kg", "1kg"]);
});

test("수량이 없는 행은 기존 약간 표기를 유지하고 소수 합계는 3자리로 정리한다", () => {
  assert.equal(formatCartAmount({ ...estimated, amount: null, unit: "TO_TASTE" }), "약간");
  const [group] = groupCartItems([
    { ...exact, amount: 0.1 },
    { ...estimated, amount: 0.2 },
  ]);
  assert.equal(formatCartAmount(group), "약 0.3g");
});
