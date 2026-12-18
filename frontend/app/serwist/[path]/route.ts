import { spawnSync } from "node:child_process";
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";

import { cacheLife } from "next/cache";

import { createSerwistRoute } from "@serwist/turbopack";

// 배포마다 오프라인 페이지 캐시를 갱신하기 위한 revision
const revision =
  spawnSync("git", ["rev-parse", "HEAD"], { encoding: "utf-8" }).stdout?.trim() ||
  crypto.randomUUID();

const CHUNK = /static\/chunks\/[\w.-]+\.(?:js|css)/g;
const RASTER = /^public\/(images|logo)\/.+\.(png|webp|jpe?g)$/;

/**
 * segments(app 바로 아래 폴더) 화면만 쓰는 JS·CSS 조각 이름(static/chunks/...). 빌드 결과의 화면별 클라이언트 매니페스트
 * (.next/server/app 아래 *_client-reference-manifest.js)에서 고른다. 다른 화면이 하나라도 쓰는 조각과 어느 매니페스트에도
 * 없는 조각(지연 로딩)은 넣지 않는다. 매니페스트를 못 읽으면 빈 집합을 돌려 아무것도 빼지 않는다
 */
function chunksOnlyUsedBy(segments: string[]): Set<string> {
  const appDir = path.join(process.cwd(), ".next", "server", "app");
  const only = new Set<string>();
  const shared = new Set<string>();
  let files: string[];
  try {
    files = readdirSync(appDir, { recursive: true, encoding: "utf-8" });
  } catch {
    return only;
  }
  for (const file of files) {
    if (!file.endsWith("_client-reference-manifest.js")) continue;
    const target = segments.includes(file.split(path.sep)[0]) ? only : shared;
    for (const [chunk] of readFileSync(path.join(appDir, file), "utf-8").matchAll(CHUNK)) {
      target.add(chunk);
    }
  }
  if (shared.size === 0) return new Set();
  for (const chunk of shared) only.delete(chunk);
  return only;
}

const serwist = createSerwistRoute({
  additionalPrecacheEntries: [{ url: "/~offline", revision }],
  // public 전체를 미리 저장하는 기본값에서 Pretendard woff2(269개, 약 3.4MB)를 뺀다.
  // 화면에 나온 글자가 든 묶음만 그때 받는 파일이라 미리 받으면 낭비다
  globIgnores: ["public/fonts/pretendard/**/*"],
  swSrc: "app/sw.ts",
  useNativeEsbuild: true,
  // 기본값은 .next/static과 public 전체를 설치 때 미리 저장한다. 일반 사용자가 쓰지 않는 두 가지를 뺀다.
  // - public 래스터 이미지(png·webp·jpg): 화면은 next/image(/_next/image?url=...)로 줄여 받으므로 원본 주소는
  //   화면에서도 오프라인에서도 쓰이지 않는다. 원본 약 8MB(재료 분류 이미지 6.3MB 포함). SVG와 앱 아이콘(icons)은 남긴다
  // - 개발용 미리보기(app/dev, 운영에서 404)와 관리자 화면만 쓰는 JS·CSS 조각. 관리자는 쓸 때 받아 런타임 캐시에 둔다
  manifestTransforms: [
    (entries) => {
      const skipChunks = chunksOnlyUsedBy(["dev", "admin"]);
      return {
        manifest: entries.filter((entry) => {
          if (RASTER.test(entry.url)) return false;
          const chunk = entry.url.match(CHUNK)?.[0];
          return !(chunk && skipChunks.has(chunk));
        }),
      };
    },
  ],
});

// 빌드할 때 sw.js 등을 미리 생성한다.
export const { generateStaticParams } = serwist;

// cacheComponents 에서는 Serwist 가 내보내는 dynamic = "force-static" 이 무시된다.
// 그대로 쓰면 esbuild 번들링이 끝나는 시점에 따라 빌드마다 정적(●)/동적(ƒ)이 바뀌고,
// 동적이 되면 standalone 운영 서버에 esbuild 가 없어 /serwist/sw.js 가 500 을 낸다.
// 번들링을 "use cache" 함수 안에서 해서 항상 빌드 때 미리 생성되게 한다. (blueprint.md §7)
async function getSerwistFile(path: string) {
  "use cache";
  // sw.js 는 빌드마다만 바뀐다. 기본 프로필(15분)을 쓰면 운영 서버가 주기적으로 다시 번들링을
  // 시도하다 esbuild 가 없어 실패 로그를 남기므로, 가장 긴 프로필로 다시 만들기를 사실상 막는다.
  cacheLife("max");
  const res = await serwist.GET(new Request("http://localhost"), {
    params: Promise.resolve({ path }),
  });
  return { body: await res.text(), contentType: res.headers.get("Content-Type") ?? "text/plain" };
}

// Serwist 가 만드는 파일. 그 밖의 경로는 런타임에 번들링을 시도하지 않고 404 로 끝낸다.
const SERWIST_FILES = new Set(["sw.js", "sw.js.map"]);

export async function GET(_request: Request, { params }: RouteContext<"/serwist/[path]">) {
  const { path } = await params;
  if (!SERWIST_FILES.has(path)) {
    return new Response("Not Found", { status: 404 });
  }
  const { body, contentType } = await getSerwistFile(path);
  return new Response(body, {
    headers: { "Content-Type": contentType, "Service-Worker-Allowed": "/" },
  });
}
