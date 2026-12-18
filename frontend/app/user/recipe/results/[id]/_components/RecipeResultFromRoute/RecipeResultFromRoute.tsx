"use client";

import { useParams } from "next/navigation";

import { parseRouteId } from "@/lib/route-id";

import { RecipeResultContainer } from "../RecipeResultContainer/RecipeResultContainer";

/**
 * 주소의 레시피 id를 브라우저에서 읽어 생성 결과를 연다. 양의 정수가 아니면 null로 보내 "레시피를 찾을 수 없어요"를 보인다.
 * 서버에서 params를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function RecipeResultFromRoute() {
  const recipeId = parseRouteId(useParams<{ id: string }>().id);
  return <RecipeResultContainer key={recipeId ?? "invalid"} recipeId={recipeId} live />;
}
