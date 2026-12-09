import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  entryPoints: [fileURLToPath(new URL("./recipe-share-coach-mark.ts", import.meta.url))],
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
let instance = 0;
async function setup(existing = new Map()) {
  const storage = existing;
  globalThis.window = {
    localStorage: {
      getItem: (key) => storage.get(key) ?? null,
      setItem: (key, value) => storage.set(key, value),
    },
  };
  const api = await import(
    `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}#${++instance}`
  );
  return { api, storage };
}
const tester10 = { userId: 10, provider: "TEST" };

test("서버의 고유 ID와 TEST 제공자가 모두 맞는 tester10만 대상이다", async () => {
  const { api } = await setup();
  for (const viewer of [
    undefined,
    { userId: 11, provider: "TEST" },
    { userId: 10, provider: "KAKAO" },
    { userId: 0, provider: "TEST" },
  ]) {
    api.requestRecipeShareCoach(viewer, 41);
    assert.equal(api.getRecipeShareCoachRequest(), null);
  }
  api.requestRecipeShareCoach(tester10, 41);
  assert.deepEqual(api.getRecipeShareCoachRequest(), { userId: 10, recipeId: 41 });
});

test("실제 표시 전에는 이력이 없고 취소·이탈한 요청은 기록하지 않는다", async () => {
  const { api, storage } = await setup();
  assert.equal(api.getRecipeShareCoachRequest(), null);
  api.requestRecipeShareCoach(tester10, 41);
  const request = api.getRecipeShareCoachRequest();
  const token = Symbol();
  assert.equal(api.claimRecipeShareCoach(request, token), true);
  assert.equal(storage.size, 0);
  api.releaseRecipeShareCoach(token);
  api.discardRecipeShareCoach(request);
  assert.equal(api.getRecipeShareCoachRequest(), null);
  assert.equal(storage.size, 0);
});

test("중복 마운트는 한 소유자만 얻고 Strict Mode 재실행은 표시 전 다시 얻을 수 있다", async () => {
  const { api } = await setup();
  api.requestRecipeShareCoach(tester10, 41);
  const request = api.getRecipeShareCoachRequest();
  const first = Symbol();
  const second = Symbol();
  assert.equal(api.claimRecipeShareCoach(request, first), true);
  assert.equal(api.claimRecipeShareCoach(request, second), false);
  assert.equal(api.markRecipeShareCoachDisplayed(request, second), false);
  api.releaseRecipeShareCoach(first);
  assert.equal(api.claimRecipeShareCoach(request, second), true);
  assert.equal(api.markRecipeShareCoachDisplayed(request, second), true);
  assert.equal(api.markRecipeShareCoachDisplayed(request, second), false);
});

test("표시 이력은 다른 레시피 상세·새 모듈(새로고침/재로그인)에도 유지되며 다른 사용자 키는 건드리지 않는다", async () => {
  const { api, storage } = await setup(
    new Map([["remake:recipe-share-coach:v1:user:11", "other-user"]]),
  );
  api.requestRecipeShareCoach(tester10, 41);
  const request = api.getRecipeShareCoachRequest();
  const token = Symbol();
  api.claimRecipeShareCoach(request, token);
  api.markRecipeShareCoachDisplayed(request, token);
  api.requestRecipeShareCoach(tester10, 42);
  assert.equal(api.getRecipeShareCoachRequest(), null);
  const reloaded = await setup(storage);
  reloaded.api.requestRecipeShareCoach(tester10, 43);
  assert.equal(reloaded.api.getRecipeShareCoachRequest(), null);
  assert.equal(storage.get(api.recipeShareCoachStorageKey(10)), "shown");
  assert.equal(storage.get(api.recipeShareCoachStorageKey(11)), "other-user");
});

test("저장소를 읽을 수 없으면 안내하지 않고 예외를 전파하지 않는다", async () => {
  const { api } = await setup();
  globalThis.window.localStorage.getItem = () => {
    throw new Error("storage blocked");
  };
  assert.doesNotThrow(() => api.requestRecipeShareCoach(tester10, 41));
  assert.equal(api.getRecipeShareCoachRequest(), null);
});

test("같은 상세의 중복 요청은 표시 소유권을 빼앗지 않는다", async () => {
  const { api } = await setup();
  api.requestRecipeShareCoach(tester10, 41);
  const request = api.getRecipeShareCoachRequest();
  const token = Symbol();
  assert.equal(api.claimRecipeShareCoach(request, token), true);
  api.requestRecipeShareCoach(tester10, 41);
  assert.equal(api.getRecipeShareCoachRequest(), request);
  assert.equal(api.markRecipeShareCoachDisplayed(request, token), true);
});
