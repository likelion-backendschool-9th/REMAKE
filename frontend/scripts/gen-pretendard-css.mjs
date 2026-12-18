// pretendard 패키지의 dynamic subset CSS에서 우리가 쓰는 굵기·woff2만 남겨 파일을 만든다.
// - public/fonts/pretendard/pretendard.<내용 해시>.css: 화면에 나온 글자가 든 묶음만 그때 받는 @font-face.
//   app/layout.tsx가 화면 그리기를 막지 않게 따로 붙인다(app/fonts/pretendard-css.ts의 주소).
//   이 CSS가 가리키는 woff2는 public/fonts/pretendard/<버전>/에 빌드 때 복사한다
//   (scripts/copy-pretendard-fonts.mjs, pnpm dev·build가 실행. 약 3.4MB라 저장소에 넣지 않음).
// - app/fonts/pretendard-css.ts: 위 CSS 주소
// - app/fonts/pretendard-preload.ts: 거의 모든 화면이 쓰는 묶음(PRELOAD). next/font/local로 불러
//   <link rel="preload">가 붙어 화면을 그리기 전에 받기 시작한다. 이 묶음은 위 CSS에서 뺀다.
//   이 묶음은 굵기별 파일 대신 가변 글꼴(PretendardVariable) 파일 하나를 쓴다.
// 굵기·미리 받을 묶음을 바꾸거나 pretendard 버전을 올리면 다시 실행한다: pnpm gen:fonts
// 쓰는 굵기: 400(content-regular·error), 500(title·content·assist), 700(display·header 등), 800(마트 배지)
// 마트 배지 약어(stores.ts의 label)를 바꿀 때도 다시 실행한다. 굵기 800은 배지 글자가 든 묶음만 남기기 때문이다.

import { createHash } from "node:crypto";
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

import * as prettier from "prettier";

const WEIGHTS = new Set(["400", "500", "700", "800"]);

// 미리 받을 묶음. 개발 미리보기 17개 화면 중 16개 이상에서 쓰인 묶음(2026-11-26 측정).
// 91은 영문·숫자·기호와 가장 자주 쓰는 한글, 89·90은 그다음으로 자주 쓰는 한글이다.
// 이 세 묶음은 모든 화면이 굵기 2~4개로 쓴다. 굵기별 파일을 따로 받으면 약 107KB·8개, 가변 글꼴 파일
// 하나씩이면 약 80KB·3개다(2026-12-17 Lighthouse 39회 계산). 다른 묶음은 화면마다 굵기 1~2개만 써서
// 굵기 하나의 약 2.2배인 가변 파일이 오히려 크다. 그래서 이 세 묶음만 가변 글꼴로 바꾼다.
const PRELOAD = ["91", "89", "90"];

const require = createRequire(import.meta.url);
const source = require.resolve("pretendard/dist/web/static/pretendard-dynamic-subset.css");
const css = readFileSync(source, "utf8");
const version = JSON.parse(
  readFileSync(join(dirname(require.resolve("pretendard/package.json")), "package.json"), "utf8"),
).version;

// CSS 파일 기준 woff2 경로. 버전마다 폴더를 나눠, 버전을 올리면 주소가 바뀌어 옛 캐시를 쓰지 않는다
const FILE_DIR = `./${version}/`;
const PUBLIC_DIR = new URL("../public/fonts/pretendard/", import.meta.url);
const VARIABLE_DIR = "../../node_modules/pretendard/dist/web/variable/woff2-dynamic-subset/";
const variableCss = readFileSync(
  require.resolve("pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css"),
  "utf8",
);
const variableFaces = (variableCss.match(/@font-face\s*{[^}]*}/g) ?? []).map((face) => ({
  subset: /subset\.(\d+)\.woff2/.exec(face)?.[1] ?? "",
  file: /url\(\.\/woff2-dynamic-subset\/([^)]+\.woff2)\)/.exec(face)?.[1] ?? "",
  range: /unicode-range:\s*([^;]+);/.exec(face)?.[1].trim() ?? "",
}));

const faces = (css.match(/@font-face\s*{[^}]*}/g) ?? [])
  .map((face) => ({
    text: face,
    weight: /font-weight:\s*(\d+)/.exec(face)?.[1] ?? "",
    subset: /subset\.(\d+)\.woff2/.exec(face)?.[1] ?? "",
    file: /url\(\.\/woff2-dynamic-subset\/([^)]+\.woff2)\)/.exec(face)?.[1] ?? "",
    range: /unicode-range:\s*([^;]+);/.exec(face)?.[1].trim() ?? "",
  }))
  .filter((face) => WEIGHTS.has(face.weight));

const isPreloaded = (face) => PRELOAD.includes(face.subset);

// 굵기 800은 마트 배지(StoreBadge)와 코치 마크의 마트 표시에만 쓴다. 그 글자가 든 묶음만 남긴다.
// 92개 묶음을 모두 두면 화면을 그리기 전에 받는 이 CSS가 커진다(800 선언만 gzip 약 13KB).
// 여기 없는 글자를 800으로 쓰면 Pretendard가 아니라 다음 대체 글꼴로 보인다. 800을 새로 쓰면 글자를 더한다.
const EXTRABOLD = "800";
const storeLabels = [
  ...readFileSync(
    new URL("../app/user/receipt/_components/StoreBadge/stores.ts", import.meta.url),
    "utf8",
  ).matchAll(/label:\s*"([^"]+)"/g),
].map((match) => match[1]);
if (storeLabels.length === 0) {
  throw new Error("stores.ts에서 마트 배지 label을 찾지 못했다");
}
const COACH_MARK_TEXT = "CU"; // 코치 마크 영수증 장면의 마트 표시(CoachMarkScenes.tsx RECEIPTS)
const extraboldCodePoints = [...new Set([...storeLabels.join(""), ...COACH_MARK_TEXT])].map(
  (char) => char.codePointAt(0),
);

const coversCodePoint = (range, codePoint) =>
  range.split(",").some((part) => {
    const [start, end = start] = part.trim().replace(/^U\+/i, "").split("-");
    return codePoint >= parseInt(start, 16) && codePoint <= parseInt(end, 16);
  });
const extraboldSubsets = new Set(
  faces
    .filter(
      (face) =>
        face.weight === EXTRABOLD &&
        extraboldCodePoints.some((codePoint) => coversCodePoint(face.range, codePoint)),
    )
    .map((face) => face.subset),
);
const missing = extraboldCodePoints.filter(
  (codePoint) =>
    !faces.some((face) => face.weight === EXTRABOLD && coversCodePoint(face.range, codePoint)),
);
if (missing.length > 0) {
  throw new Error(`굵기 ${EXTRABOLD} 묶음에 없는 글자: ${String.fromCodePoint(...missing)}`);
}
const isUnusedExtrabold = (face) => face.weight === EXTRABOLD && !extraboldSubsets.has(face.subset);
const subsetList = (subsets) => [...subsets].sort((a, b) => Number(a) - Number(b)).join(", ");

const kept = faces
  .filter((face) => !isPreloaded(face) && !isUnusedExtrabold(face))
  .map((face) =>
    face.text
      // woff 대체 파일은 빼고 woff2만 남긴다(지원 브라우저는 모두 woff2를 읽음)
      .replace(/,\s*url\([^)]*\.woff\)\s*format\('woff'\)/, "")
      .replace(/url\(\.\/woff2-dynamic-subset\//, `url(${FILE_DIR}`),
  );

const header = `/* 생성 파일: 직접 고치지 말 것. scripts/gen-pretendard-css.mjs (pnpm gen:fonts)
   pretendard ${version} dynamic subset, 굵기 ${[...WEIGHTS].join("/")}, woff2만.
   글자 묶음(unicode-range)마다 파일이 나뉘어 있어 화면에 나온 글자가 든 묶음만 받는다.
   미리 받는 묶음(${PRELOAD.join(", ")}, 가변 글꼴)은 pretendard-preload.ts에 있다.
   굵기 ${EXTRABOLD}은 마트 배지 글자가 든 묶음(${subsetList(extraboldSubsets)})만 둔다. 그중 ${subsetList(PRELOAD.filter((subset) => extraboldSubsets.has(subset)))}은 미리 받는 가변 글꼴에 있다.
   Pretendard: SIL Open Font License 1.1 (https://github.com/orioncactus/pretendard) */
`;

// 내용이 바뀌면 파일 이름이 바뀌게 해, 오래 캐시해도 옛 선언을 쓰지 않는다(next.config.ts의 /fonts/pretendard 헤더)
const cssText = `${header}\n${kept.join("\n")}\n`;
const cssName = `pretendard.${createHash("sha256").update(cssText).digest("hex").slice(0, 10)}.css`;
mkdirSync(PUBLIC_DIR, { recursive: true });
for (const name of readdirSync(PUBLIC_DIR)) {
  if (/^pretendard\..*\.css$/.test(name)) rmSync(new URL(name, PUBLIC_DIR));
}
writeFileSync(new URL(cssName, PUBLIC_DIR), cssText);

const hrefPath = fileURLToPath(new URL("../app/fonts/pretendard-css.ts", import.meta.url));
const hrefCode = `// 생성 파일: 직접 고치지 말 것. scripts/gen-pretendard-css.mjs (pnpm gen:fonts)
// 미리 받지 않는 Pretendard 묶음의 @font-face CSS 주소. app/layout.tsx가 화면 그리기를 막지 않게 붙인다.
export const PRETENDARD_CSS_HREF = "/fonts/pretendard/${cssName}";
`;
writeFileSync(
  hrefPath,
  await prettier.format(hrefCode, {
    ...(await prettier.resolveConfig(hrefPath)),
    filepath: hrefPath,
  }),
);

// next/font/local은 값을 코드에 그대로 적어야 해서(정적 분석) 묶음마다 호출을 하나씩 만든다.
// font-family를 Pretendard로 바꿔 위 CSS의 나머지 묶음과 한 글꼴로 이어 쓴다.
// 가변 글꼴 파일 하나를 굵기마다 따로 선언한다(같은 파일이라 한 번만 받는다). 굵기 범위("45 920")로
// 한 번에 선언하면 굵기 하나로 선언한 위 CSS의 묶음과 다른 글꼴로 취급돼, 브라우저가 둘 중 하나만
// 골라 나머지 묶음의 글자가 대체 글꼴로 보인다.
// 대체 글꼴 크기 맞춤은 globals.css의 Pretendard Fallback이 맡으므로 next/font 것은 끈다.
const preloadFaces = PRELOAD.map((subset) => {
  const variable = variableFaces.filter((face) => face.subset === subset);
  const staticRanges = new Set(
    faces.filter((face) => face.subset === subset).map((face) => face.range),
  );
  if (variable.length !== 1 || staticRanges.size !== 1 || !staticRanges.has(variable[0].range)) {
    throw new Error(`묶음 ${subset}: 가변 글꼴 파일이나 글자 범위가 굵기별 파일과 다르다`);
  }
  const src = [...WEIGHTS]
    .map(
      (weight) =>
        `{ path: "${VARIABLE_DIR}${variable[0].file}", weight: "${weight}", style: "normal" }`,
    )
    .join(",\n");
  return `export const pretendardSubset${subset} = localFont({
  src: [${src}],
  display: "swap",
  adjustFontFallback: false,
  declarations: [
    { prop: "font-family", value: "Pretendard" },
    { prop: "unicode-range", value: "${variable[0].range}" },
  ],
});`;
});

const preloadPath = fileURLToPath(new URL("../app/fonts/pretendard-preload.ts", import.meta.url));
const preloadCode = `// 생성 파일: 직접 고치지 말 것. scripts/gen-pretendard-css.mjs (pnpm gen:fonts)
// 거의 모든 화면이 쓰는 Pretendard ${version} 묶음(가변 글꼴). app/layout.tsx에서 불러 모든 화면에 미리 받기가 붙는다.
// Pretendard: SIL Open Font License 1.1 (https://github.com/orioncactus/pretendard)

import localFont from "next/font/local";

${preloadFaces.join("\n\n")}
`;
writeFileSync(
  preloadPath,
  await prettier.format(preloadCode, {
    ...(await prettier.resolveConfig(preloadPath)),
    filepath: preloadPath,
  }),
);

process.stdout.write(
  `public/fonts/pretendard/${cssName}: @font-face ${kept.length}개 (원본 ${faces.length}개 중 미리 받기 ${faces.filter(isPreloaded).length}개, 안 쓰는 굵기 ${EXTRABOLD} ${faces.filter((face) => !isPreloaded(face) && isUnusedExtrabold(face)).length}개 제외)\n` +
    `app/fonts/pretendard-preload.ts: 묶음 ${PRELOAD.length}개 (가변 글꼴)\n`,
);
