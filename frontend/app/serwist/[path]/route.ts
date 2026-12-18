import { spawnSync } from "node:child_process";

import { cacheLife } from "next/cache";

import { createSerwistRoute } from "@serwist/turbopack";

// 배포마다 오프라인 페이지 캐시를 갱신하기 위한 revision
const revision =
  spawnSync("git", ["rev-parse", "HEAD"], { encoding: "utf-8" }).stdout?.trim() ||
  crypto.randomUUID();

const serwist = createSerwistRoute({
  additionalPrecacheEntries: [{ url: "/~offline", revision }],
  swSrc: "app/sw.ts",
  useNativeEsbuild: true,
  // 기본값은 public 전체를 설치 때 미리 저장한다. 화면은 public 래스터 이미지(png·webp·jpg)를 next/image
  // (/_next/image?url=...)로 줄여 받으므로 원본 주소는 화면에서도 오프라인에서도 쓰이지 않는다.
  // 빼지 않으면 첫 방문 때 원본 약 8MB(재료 분류 이미지 6.3MB 포함)를 받는다. 원본 주소로 받는 SVG와 앱 아이콘(icons)은 남긴다
  manifestTransforms: [
    (entries) => ({
      manifest: entries.filter(
        (entry) => !/^public\/(images|logo)\/.+\.(png|webp|jpe?g)$/.test(entry.url),
      ),
    }),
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
