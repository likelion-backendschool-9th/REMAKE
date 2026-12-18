"use client";

import { useParams, useSearchParams } from "next/navigation";

import { parseRouteId } from "@/lib/route-id";

import { CookContainer } from "../CookContainer/CookContainer";

/**
 * 주소의 레시피 id와 ?mealPlanSlotId=(식단표에서 옴)를 브라우저에서 읽어 재료 차감을 연다.
 * 서버에서 params를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function CookFromRoute() {
  const recipeId = parseRouteId(useParams<{ id: string }>().id);
  const mealPlanSlotId = parseRouteId(useSearchParams().get("mealPlanSlotId"));
  return (
    <CookContainer
      key={recipeId ?? "invalid"}
      recipeId={recipeId}
      mealPlanSlotId={mealPlanSlotId}
      live
    />
  );
}
