"use client";

import { useParams } from "next/navigation";

import { parseRouteId } from "@/lib/route-id";

import { EditSharedRecipeContainer } from "../EditSharedRecipeContainer/EditSharedRecipeContainer";

/**
 * 주소의 공유 레시피 id를 브라우저에서 읽어 수정 화면을 연다. 레시피가 바뀌면 입력 상태를 새로 시작한다.
 * 서버에서 params를 읽으면 응답 전체가 요청마다 동적 렌더(no-store)가 되어, 목록에서 누를 때마다
 * 서버 왕복을 한 번 더 기다리고 HTML 캐시와 bfcache도 못 쓴다
 */
export function EditSharedRecipeFromRoute() {
  const id = parseRouteId(useParams<{ id: string }>().id);
  return <EditSharedRecipeContainer key={id ?? "invalid"} sharedRecipeId={id} live />;
}
