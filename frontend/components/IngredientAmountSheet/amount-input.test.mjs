import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

// 기존 빌드 도구로 TS와 경로 별칭을 읽는다. 별도 테스트 프레임워크는 필요하지 않다.
const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./amount-input.ts", import.meta.url))],
  tsconfig: fileURLToPath(new URL("../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { amountSchema, toAmountInput } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

const accepts = (value) => amountSchema.safeParse({ value }).success;

test("서버처럼 소수점 아래 3자리까지 받는다", () => {
  for (const value of ["1", "0.5", "1.25", "0.985", "250", "9999999"]) {
    assert.equal(accepts(value), true, value);
  }
});

test("소수점 아래 4자리, 0, 형식이 틀린 값은 받지 않는다", () => {
  for (const value of ["0.9851", "1.2345", "0", "0.000", "01", "1.", ".5", "1/2", "10000000"]) {
    assert.equal(accepts(value), false, value);
  }
});

test("저장된 소수 수량(0.985)을 그대로 입력칸에 넣으면 검사를 통과한다", () => {
  assert.equal(toAmountInput(0.985), "0.985");
  assert.equal(accepts(toAmountInput(0.985)), true);
  assert.equal(toAmountInput(0), "");
});
