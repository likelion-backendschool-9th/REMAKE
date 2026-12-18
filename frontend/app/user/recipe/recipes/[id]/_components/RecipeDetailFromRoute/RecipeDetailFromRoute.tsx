"use client";

import { useParams, useSearchParams } from "next/navigation";

import type { ClientEventProperties } from "@/lib/events";
import { parseRouteId } from "@/lib/route-id";

import { RecipeDetailContainer } from "../RecipeDetailContainer/RecipeDetailContainer";

type RecipeDetailOrigin = ClientEventProperties["recipe_detail_viewed"]["detail_origin"];

/**
 * 주소의 레시피 id와 ?origin=·?mealPlanSlotId=(식단표에서 옴)를 브라우저에서 읽어 상세를 연다.
 * 서버에서 params·searchParams를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function RecipeDetailFromRoute() {
  const { id } = useParams<{ id: string }>();
  const search = useSearchParams();
  const recipeId = parseRouteId(id);
  const mealPlanSlotId = parseRouteId(search.get("mealPlanSlotId"));
  const detailOrigin: RecipeDetailOrigin =
    search.get("origin") === "meal_plan" || mealPlanSlotId !== null ? "meal_plan" : "saved";

  return (
    <RecipeDetailContainer
      key={recipeId ?? "invalid"}
      recipeId={recipeId}
      detailOrigin={detailOrigin}
      mealPlanSlotId={mealPlanSlotId}
      live
    />
  );
}
