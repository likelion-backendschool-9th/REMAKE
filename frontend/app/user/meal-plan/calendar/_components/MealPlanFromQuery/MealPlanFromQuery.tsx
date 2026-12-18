"use client";

import { useSearchParams } from "next/navigation";

import { MealPlanContainer } from "../MealPlanContainer/MealPlanContainer";

/**
 * 주소의 ?mealPlanId=(완료 알림에서 옴)를 브라우저에서 읽어 그 식단표를 연다.
 * 서버에서 searchParams를 읽으면 화면 전체가 요청마다 동적 렌더(no-store)가 되어 HTML 캐시와 bfcache를 못 쓴다
 */
export function MealPlanFromQuery() {
  const raw = useSearchParams().get("mealPlanId");
  // 양의 정수가 아니면 무시하고 오늘을 고른다
  const focusMealPlanId = raw && /^[1-9]\d*$/.test(raw) ? Number(raw) : null;
  return <MealPlanContainer live focusMealPlanId={focusMealPlanId} />;
}
