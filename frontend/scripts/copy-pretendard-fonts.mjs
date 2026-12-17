// public/fonts/pretendard/pretendard.<해시>.css가 가리키는 woff2를 pretendard 패키지에서 public으로 복사한다.
// 그 CSS는 app/layout.tsx가 화면 그리기를 막지 않게 따로 붙이므로, 번들러가 woff2를 처리하지 않는다.
// 파일이 269개·약 3.4MB라 저장소에 넣지 않고 pnpm dev·build 때마다 복사한다(이미 있으면 건너뜀).
// CSS는 scripts/gen-pretendard-css.mjs(pnpm gen:fonts)가 만든다.

import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";

const require = createRequire(import.meta.url);
const sourceDir = join(
  dirname(require.resolve("pretendard/dist/web/static/pretendard-dynamic-subset.css")),
  "woff2-dynamic-subset",
);
const publicDir = new URL("../public/fonts/pretendard/", import.meta.url);

const cssNames = readdirSync(publicDir).filter((name) => /^pretendard\..*\.css$/.test(name));
if (cssNames.length !== 1) {
  throw new Error(
    `public/fonts/pretendard에 pretendard.*.css가 하나여야 한다: ${cssNames.join(", ")}`,
  );
}
const css = readFileSync(new URL(cssNames[0], publicDir), "utf8");
const files = [...css.matchAll(/url\(\.\/([^/]+)\/([^)]+\.woff2)\)/g)].map(([, dir, file]) => ({
  dir,
  file,
}));
const dirs = new Set(files.map(({ dir }) => dir));
if (dirs.size !== 1) {
  throw new Error(`woff2 폴더가 하나여야 한다: ${[...dirs].join(", ")}`);
}
const [versionDir] = dirs;

// 옛 버전 폴더는 지운다
for (const entry of readdirSync(publicDir, { withFileTypes: true })) {
  if (entry.isDirectory() && entry.name !== versionDir) {
    rmSync(new URL(`${entry.name}/`, publicDir), { recursive: true });
  }
}

const target = new URL(`${versionDir}/`, publicDir);
mkdirSync(target, { recursive: true });
let copied = 0;
for (const { file } of files) {
  if (existsSync(new URL(file, target))) continue;
  copyFileSync(join(sourceDir, file), new URL(file, target));
  copied += 1;
}
process.stdout.write(
  `public/fonts/pretendard/${versionDir}: woff2 ${files.length}개 (새로 복사 ${copied}개)\n`,
);
