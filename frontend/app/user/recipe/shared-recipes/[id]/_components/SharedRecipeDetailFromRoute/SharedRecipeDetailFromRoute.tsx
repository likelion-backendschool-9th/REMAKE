"use client";

import { useParams, useSearchParams } from "next/navigation";

import type { ClientEventProperties } from "@/lib/events";
import { parseRouteId } from "@/lib/route-id";

import { SharedRecipeDetailContainer } from "../SharedRecipeDetailContainer/SharedRecipeDetailContainer";

type ViewContext = Omit<ClientEventProperties["shared_recipe_viewed"], "shared_recipe_id">;

/**
 * 주소의 공유 레시피 id와 ?from=·?rankBucket=(어디서 열었는지, 조회 이벤트용)을 브라우저에서 읽어 상세를 연다.
 * 서버에서 params·searchParams를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function SharedRecipeDetailFromRoute() {
  const id = parseRouteId(useParams<{ id: string }>().id);
  const search = useSearchParams();
  // 같은 키가 여러 번 오면 서버에서 읽을 때처럼 값이 없는 것으로 본다
  const one = (key: string) => {
    const values = search.getAll(key);
    return values.length === 1 ? values[0] : undefined;
  };
  const from = one("from");
  const bucket = one("rankBucket");
  const viewContext: ViewContext | null =
    from === "top3" || from === "ranking" || from === "search"
      ? {
          view_from: from,
          rank_bucket:
            bucket === "1-3" || bucket === "4-10" || bucket === "11-100" ? bucket : "none",
        }
      : null;

  return (
    <SharedRecipeDetailContainer
      key={id ?? "invalid"}
      sharedRecipeId={id}
      viewContext={viewContext}
      live
    />
  );
}
