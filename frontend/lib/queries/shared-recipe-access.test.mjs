import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  stdin: {
    contents: 'export * from "./shared-recipe-access"; export { ApiError } from "../api/errors";',
    resolveDir: fileURLToPath(new URL(".", import.meta.url)),
    loader: "ts",
  },
  tsconfig: fileURLToPath(new URL("../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { ApiError, isHiddenSharedRecipeError, deniedSharedRecipeAccess } = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);

const hidden = () =>
  new ApiError({
    status: 403,
    code: "FORBIDDEN",
    details: { status: "HIDDEN", canEdit: false, canDelete: false },
  });

test("숨김은 서버의 상태·권한 응답으로만 구분하고 내용 없는 상태를 반환한다", () => {
  const error = hidden();
  assert.equal(isHiddenSharedRecipeError(error), true);
  assert.deepEqual(deniedSharedRecipeAccess(error), { state: "hidden", error });
  assert.equal("recipe" in deniedSharedRecipeAccess(error), false);
});

test("일반 운영자 권한 오류와 숨김처럼 보이는 메시지는 숨김으로 추정하지 않는다", () => {
  for (const error of [
    new ApiError({ status: 403, code: "FORBIDDEN", message: "운영자가 숨긴 공유 글입니다." }),
    new ApiError({ status: 403, code: "FORBIDDEN", details: { status: "HIDDEN" } }),
    new ApiError({
      status: 403,
      code: "FORBIDDEN",
      details: { status: "HIDDEN", canEdit: true, canDelete: false },
    }),
    {
      status: 403,
      code: "FORBIDDEN",
      details: { status: "HIDDEN", canEdit: false, canDelete: false },
    },
  ]) {
    assert.equal(isHiddenSharedRecipeError(error), false);
    assert.equal(deniedSharedRecipeAccess(error), null);
  }
});

test("타인·삭제·미존재의 404는 숨김을 노출하지 않는 접근 불가 상태다", () => {
  const error = new ApiError({ status: 404, code: "SHARED_RECIPE_NOT_FOUND" });
  assert.deepEqual(deniedSharedRecipeAccess(error), { state: "unavailable", error });
  assert.equal(isHiddenSharedRecipeError(error), false);
});

test("401·네트워크·5xx 등 재시도 가능한 오류를 영구 접근 거절로 캐시하지 않는다", () => {
  for (const error of [
    new ApiError({ status: 401, code: "UNAUTHORIZED" }),
    new ApiError({ status: 500, code: "INTERNAL_ERROR" }),
    new ApiError({ status: null, code: "NETWORK_OFFLINE" }),
    new Error("network"),
  ])
    assert.equal(deniedSharedRecipeAccess(error), null);
});
