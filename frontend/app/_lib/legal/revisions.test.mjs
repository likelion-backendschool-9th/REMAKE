import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { test } from "node:test";
import { fileURLToPath } from "node:url";

import { build } from "esbuild";

const { outputFiles } = await build({
  stdin: {
    contents: 'export * from "./terms-of-service"; export * from "./privacy-policy";',
    resolveDir: fileURLToPath(new URL(".", import.meta.url)),
    loader: "ts",
  },
  tsconfig: fileURLToPath(new URL("../../../tsconfig.json", import.meta.url)),
  bundle: true,
  platform: "node",
  format: "esm",
  write: false,
});
const legal = await import(
  `data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString("base64")}`
);
const { TERMS_OF_SERVICE, PRIVACY_POLICY } = legal;

function section(document, title) {
  const matches = document.sections.filter((item) => item.title === title);
  assert.equal(matches.length, 1, `조항 제목 확인: ${title}`);
  return matches[0];
}

test("공개 약관은 탈퇴·숨김 유예·30일 보관·재공개 금지·30일 전 고지를 표시한다", () => {
  const account = section(TERMS_OF_SERVICE, "제3조 가입과 계정");
  const withdrawal = account.blocks.find((block) => block.type === "ordered").items[2];
  assert.match(withdrawal, /2027년 1월 1일 이후 시행되는 숨김 글 보관·정리 기준/);
  const sharing = section(TERMS_OF_SERVICE, "제6조 공유 공간");
  const items = sharing.blocks.find((block) => block.type === "ordered").items;
  assert.equal(items.length, 8);
  assert.match(items[3], /신고 접수만으로 작성자의 수정·삭제를 제한하지 않습니다/);
  assert.match(items[4], /2027년 1월 1일 전까지는 작성자가 삭제할 수 있습니다/);
  assert.match(
    items[5],
    /2027년 1월 1일부터 운영자가 위반을 확인해 숨긴 글은 작성자가 수정하거나 삭제할 수 없습니다/,
  );
  assert.match(
    items[6],
    /2027년 1월 1일부터, 숨김 글의 제목·사진은 최초 운영자 숨김 처리 시점부터 30일이 지나면 시스템이 삭제/,
  );
  assert.match(items[6], /그 전에 숨긴 글도 같은 기준을 따릅니다/);
  assert.doesNotMatch(items[6], /2027년 1월 1일부터 적용되는 숨김 글/);
  assert.match(items[7], /자동으로 다시 공개되지 않습니다/);
  const changes = section(TERMS_OF_SERVICE, "제10조 약관 변경");
  assert.match(
    changes.blocks[0].text,
    /제6조 제6·7항은 2026년 12월 2일 공지.*2027년 1월 1일부터 시행/,
  );
});

test("공개 처리방침은 보관 행을 구분하고 최소 이력을 표 바로 뒤에 한 번 표시한다", () => {
  const { blocks } = section(PRIVACY_POLICY, "제2조 보유 기간과 파기");
  const tableIndex = blocks.findIndex((block) => block.type === "table");
  assert.ok(tableIndex >= 0);
  const rows = blocks[tableIndex].rows;
  assert.equal(rows.filter((row) => row[0] === "공유한 레시피·조리 사진").length, 0);
  assert.equal(rows.filter((row) => row[0] === "공개 공유 글·조리 사진").length, 1);
  const hidden = rows.filter((row) => row[0] === "운영자가 숨긴 공유 글의 제목·조리 사진");
  assert.equal(hidden.length, 1);
  assert.match(hidden[0][1], /2027년 1월 1일 전까지는 작성자가 지울 때까지 보관/);
  assert.match(
    hidden[0][1],
    /2027년 1월 1일부터는 최초 숨김 처리 시점부터 30일이 지나면 시스템이 삭제/,
  );
  assert.match(hidden[0][1], /그 전에 숨긴 글도 같은 기준 적용/);
  assert.equal(blocks[tableIndex + 1].type, "paragraph");
  assert.match(blocks[tableIndex + 1].text, /기존 최소 이력은 기존 보존 기준을 유지/);
  assert.equal(
    blocks.filter((block) => block.type === "paragraph" && block.text.includes("기존 최소 이력은"))
      .length,
    1,
  );
  assert.equal(blocks[tableIndex + 2].type, "bullets");
  assert.match(blocks[tableIndex + 2].items[0], /^파기 방법:/);
});

test("공개 문서는 확정 시행일을 사용하고 비활성 개정안 export를 남기지 않는다", async () => {
  for (const [name, document] of [
    ["terms-of-service", TERMS_OF_SERVICE],
    ["privacy-policy", PRIVACY_POLICY],
  ]) {
    assert.equal(document.effectiveDate, "2026년 12월 2일");
    for (const [lang, date] of [
      ["developer", "- 시행일: 2026년 12월 2일"],
      ["agent", "- Effective date: December 2, 2026"],
    ]) {
      const markdown = await readFile(
        new URL(`../../../../docs/${lang}/${name}.md`, import.meta.url),
        "utf8",
      );
      const current = markdown.split("## #473")[0];
      assert.ok(current.includes(date));
      assert.ok(!current.includes("시행일 미정"));
      assert.ok(!current.includes("awaiting activation"));
    }
  }
  assert.equal("TERMS_OF_SERVICE_REVISION" in legal, false);
  assert.equal("PRIVACY_POLICY_REVISION" in legal, false);
});

test("공개 정책 문구는 한글 현행 원문과 같고 기존 제재 표를 유지한다", async () => {
  const source = async (name) =>
    (
      await readFile(new URL(`../../../../docs/developer/${name}.md`, import.meta.url), "utf8")
    ).split("## #473")[0];
  const terms = await source("terms-of-service");
  const account = section(TERMS_OF_SERVICE, "제3조 가입과 계정");
  assert.ok(terms.includes(account.blocks.find((block) => block.type === "ordered").items[2]));
  const sharing = section(TERMS_OF_SERVICE, "제6조 공유 공간");
  for (const text of sharing.blocks.find((block) => block.type === "ordered").items) {
    assert.ok(terms.includes(text), `한글 약관 원문 누락: ${text}`);
  }
  assert.deepEqual(sharing.blocks.find((block) => block.type === "table").rows, [
    ["1차", "7일 동안 레시피 공유 정지"],
    ["2차", "30일 동안 레시피 공유 정지"],
    ["3차", "30일 동안 계정 이용 정지"],
    ["4차", "계정 이용 정지(영구)"],
  ]);
  const privacy = await source("privacy-policy");
  const blocks = section(PRIVACY_POLICY, "제2조 보유 기간과 파기").blocks;
  for (const row of blocks.find((block) => block.type === "table").rows) {
    for (const text of row) assert.ok(privacy.includes(text), `한글 보유 기간 원문 누락: ${text}`);
  }
  const minimum = blocks.find(
    (block) => block.type === "paragraph" && block.text.includes("기존 최소 이력은"),
  );
  assert.ok(privacy.includes(minimum.text));
});
