"use client";

import { useMealPlanWatch } from "./hook";

/**
 * /user 레이아웃에 한 번 둔다. 식단표 생성 감시·결과 토스트·식단표/횟수 갱신을 알림 띠와 분리한다.
 * 알림 띠가 없는 화면(설정 등)에서도 결과가 오면 FlashToastHost로 토스트를 띄운다.
 */
export function MealPlanWatchHost() {
  useMealPlanWatch();
  return null;
}
