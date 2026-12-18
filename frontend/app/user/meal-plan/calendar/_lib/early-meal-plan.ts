// 식단표(/user/meal-plan/calendar)를 새로 열 때 이번 달 달력(API 39)과 오늘 식단(API 40)을 하이드레이션 전에 부른다.
// 식단표는 주소 값(?mealPlanId=)을 브라우저에서 읽는 정적 HTML이라 실제 화면은 하이드레이션 뒤에 그려지고,
// 그때 쿼리를 시작하면 달력 → 하루 식단 순서로 왕복 두 번을 기다린다. 앱 공통 모듈을 읽을 때 둘을 함께 시작해 이 대기를 없앤다.
// 공용 프로바이더에서 부르는 것은 알림 요약(early-notice-summary)과 같은 체크리스트 예외다(frontend-performance §1).
// 식단표만 아는 코드라 공용 app/_lib가 아니라 이 라우트 폴더에 둔다(blueprint §3 4번: 공용 코드는 특정 화면을 모른다).
// 받은 값은 메모리 QueryClient에만 둔다(frontend-performance §3). MSW 모드에서는 목 서버가 준비되기 전이라 보내지 않는다.
// 알림 진입(?mealPlanId=)은 그 식단표 시작일을 달력에서 찾은 뒤 날짜를 고르므로 이번 달 달력만 부른다.
// 이 기기에서 식단표가 없다고 본 적이 있으면 빈 화면이라 하루 식단을 그리지 않으므로 부르지 않는다.

import type { QueryClient } from "@tanstack/react-query";

import { todayInKst } from "@/lib/dayjs";
import { env } from "@/lib/env";

import { mealPlanCalendarQuery, mealPlanDayQuery } from "../_components/MealPlanContainer/api";
import { readMealPlanPresence } from "./meal-plan-presence";

const MEAL_PLAN_CALENDAR_PATH = "/user/meal-plan/calendar";

export function prefetchMealPlanOnFirstLoad(getClient: () => QueryClient) {
  if (typeof window === "undefined" || env.apiMocking) return;
  const { pathname, search } = window.location;
  if (pathname !== MEAL_PLAN_CALENDAR_PATH) return;
  const client = getClient();
  const today = todayInKst();
  void client.prefetchQuery(mealPlanCalendarQuery(today.slice(0, 7)));
  if (new URLSearchParams(search).has("mealPlanId") || readMealPlanPresence() === false) return;
  void client.prefetchQuery(mealPlanDayQuery(today));
}
