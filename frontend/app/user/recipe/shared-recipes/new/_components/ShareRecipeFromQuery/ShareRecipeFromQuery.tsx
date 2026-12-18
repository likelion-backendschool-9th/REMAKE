"use client";

import { useSearchParams } from "next/navigation";

import { parseRouteId } from "@/lib/route-id";

import { ShareRecipeContainer } from "../ShareRecipeContainer/ShareRecipeContainer";

/**
 * 주소의 ?recipeId=를 브라우저에서 읽어 공유할 레시피를 연다.
 * 서버에서 searchParams를 읽으면 화면 전체가 요청마다 동적 렌더(no-store)가 되어 HTML 캐시와 bfcache를 못 쓴다
 */
export function ShareRecipeFromQuery() {
  const values = useSearchParams().getAll("recipeId");
  const raw = values.length === 1 ? values[0] : null;
  const id = parseRouteId(raw);
  // 레시피가 바뀌면 입력 상태를 새로 시작한다
  return <ShareRecipeContainer key={id ?? "invalid"} recipeId={id} live />;
}
