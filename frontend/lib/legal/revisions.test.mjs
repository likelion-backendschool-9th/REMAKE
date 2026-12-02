import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  stdin: {
    contents: 'export * from "./terms-of-service"; export * from "./privacy-policy";',
    resolveDir: fileURLToPath(new URL(".", import.meta.url)),
    loader: "ts",
  },
  tsconfig: fileURLToPath(new URL("../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const { TERMS_OF_SERVICE, TERMS_OF_SERVICE_REVISION, PRIVACY_POLICY, PRIVACY_POLICY_REVISION } =
  await import(
    `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
  );

function section(document, title) {
  const matches = document.sections.filter((item) => item.title === title);
  assert.equal(matches.length, 1, `조항 제목 확인: ${title}`);
  return matches[0];
}

test("약관 개정안은 탈퇴 조항과 공유 7개 항을 실제로 교체한다", () => {
  const account = section(TERMS_OF_SERVICE_REVISION, "제3조 가입과 계정");
  const withdrawal = account.blocks.find((block) => block.type === "ordered").items[2];
  assert.match(withdrawal, /최초 숨김 시점부터의 30일 정리 기한을 유지/);
  const sharing = section(TERMS_OF_SERVICE_REVISION, "제6조 공유 공간");
  const items = sharing.blocks.find((block) => block.type === "ordered").items;
  assert.equal(items.length, 7);
  assert.match(items[3], /신고 접수만으로 작성자의 수정·삭제를 제한하지 않습니다/);
  assert.match(items[4], /숨긴 글은 작성자가 수정하거나 삭제할 수 없습니다/);
  assert.match(items[5], /최초 운영자 숨김 처리 시점부터 30일/);
  assert.match(items[6], /자동으로 다시 공개되지 않습니다/);
});

test("처리방침 개정안은 공유 보관 행을 공개·숨김으로 나누고 표 바로 뒤에 최소 이력을 둔다", () => {
  const { blocks } = section(PRIVACY_POLICY_REVISION, "제2조 보유 기간과 파기");
  const tableIndex = blocks.findIndex((block) => block.type === "table");
  assert.ok(tableIndex >= 0);
  const rows = blocks[tableIndex].rows;
  assert.equal(rows.filter((row) => row[0] === "공유한 레시피·조리 사진").length, 0);
  assert.equal(rows.filter((row) => row[0] === "공개 공유 글·조리 사진").length, 1);
  const hidden = rows.filter((row) => row[0] === "운영자가 숨긴 공유 글의 제목·조리 사진");
  assert.equal(hidden.length, 1);
  assert.match(hidden[0][1], /최초 숨김 처리 시점부터 30일간 비공개 보관/);
  assert.equal(blocks[tableIndex + 1].type, "paragraph");
  assert.match(blocks[tableIndex + 1].text, /기존 최소 이력은 기존 보존 기준을 유지/);
  assert.equal(blocks[tableIndex + 2].type, "bullets");
  assert.match(blocks[tableIndex + 2].items[0], /^파기 방법:/);
});

test("개정안 준비는 현행 약관 본문·보관 행·시행일을 바꾸지 않는다", () => {
  const sharing = section(TERMS_OF_SERVICE, "제6조 공유 공간");
  assert.match(
    sharing.blocks.find((block) => block.type === "ordered").items[4],
    /언제든지 지울 수 있습니다/,
  );
  const retention = section(PRIVACY_POLICY, "제2조 보유 기간과 파기");
  assert.equal(
    retention.blocks
      .find((block) => block.type === "table")
      .rows.filter((row) => row[0] === "공유한 레시피·조리 사진").length,
    1,
  );
  for (const document of [TERMS_OF_SERVICE, PRIVACY_POLICY]) {
    assert.equal(document.effectiveDate, "2026년 12월 1일");
  }
  for (const document of [TERMS_OF_SERVICE_REVISION, PRIVACY_POLICY_REVISION]) {
    assert.equal(document.effectiveDate, "시행일 미정");
  }
});

test("개정 대상 밖의 조항과 공유 제재 표는 유지한다", () => {
  for (const [current, revision, changed] of [
    [TERMS_OF_SERVICE, TERMS_OF_SERVICE_REVISION, ["제3조 가입과 계정", "제6조 공유 공간"]],
    [PRIVACY_POLICY, PRIVACY_POLICY_REVISION, ["제2조 보유 기간과 파기"]],
  ]) {
    assert.equal(revision.sections.length, current.sections.length);
    for (const original of current.sections) {
      if (!changed.includes(original.title)) {
        assert.deepEqual(section(revision, original.title), original);
      }
    }
  }
  const table = (document) =>
    section(document, "제6조 공유 공간").blocks.find((block) => block.type === "table");
  assert.deepEqual(table(TERMS_OF_SERVICE_REVISION), table(TERMS_OF_SERVICE));
});
