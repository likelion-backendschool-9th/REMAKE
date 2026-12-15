import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

// 기존 빌드 도구로 TS와 경로 별칭을 읽는다(app/_components/IngredientForm/unit-amount.test.mjs와 같은 방식)
const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./update-body.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../../../../../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { withConfirmedUnit } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

test("이름·카테고리를 바꾸면 화면 단위를 confirmedUnit으로 붙인다", () => {
  assert.deepEqual(withConfirmedUnit({ name: "대파" }, "BUNCH"), {
    name: "대파",
    confirmedUnit: "BUNCH",
  });
  assert.deepEqual(withConfirmedUnit({ categoryCode: "VEGETABLE" }, "EA"), {
    categoryCode: "VEGETABLE",
    confirmedUnit: "EA",
  });
});

test("수량만 바꿔도 confirmedUnit을 붙인다(#607 리뷰: 다른 기기에서 이름이 바뀐 경우)", () => {
  assert.deepEqual(withConfirmedUnit({ amount: 3 }, "PACK"), { amount: 3, confirmedUnit: "PACK" });
});

test("보관 위치·소비 기한·가격만 바꾸거나 단위가 없으면 붙이지 않는다", () => {
  assert.deepEqual(withConfirmedUnit({ storage: "FREEZER", price: null }, "PACK"), {
    storage: "FREEZER",
    price: null,
  });
  assert.deepEqual(withConfirmedUnit({ amount: 3 }, null), { amount: 3 });
});
