"use client";

import { useParams } from "next/navigation";

import { parseRouteId } from "@/lib/route-id";

import { EditIngredientContainer } from "../EditIngredientContainer/EditIngredientContainer";

/**
 * 주소의 재료 id를 브라우저에서 읽어 수정 화면을 연다. 양의 정수가 아니면 null로 보내 "재료를 찾을 수 없어요"를 보인다.
 * 서버에서 params를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function EditIngredientFromRoute() {
  const ingredientId = parseRouteId(useParams<{ id: string }>().id);
  return (
    <EditIngredientContainer key={ingredientId ?? "invalid"} ingredientId={ingredientId} live />
  );
}
