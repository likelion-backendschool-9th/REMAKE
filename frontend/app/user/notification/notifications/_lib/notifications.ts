// 알림 화면(p6) 값. 모양은 API 44(GET /user/notifications) 응답 content 한 줄을 따랐다.
// 화면은 NotificationsScreen/hook.ts에서 API 44 응답을 20개씩 이어 받는다.

import type { components } from "@/api/schema";
import { dayjs } from "@/lib/dayjs";
import { formatDaysAgo } from "@/lib/format";

export type NotificationType =
  "EXPIRY_SOON" | "EXPIRED" | "MEAL_PLAN_COMPLETED" | "MEAL_PLAN_FAILED" | "RECIPE_EXPIRING";

export type NotificationItem = {
  id: number;
  type: NotificationType;
  /** 서버가 만든 문구 그대로 */
  message: string;
  /** MEAL_PLAN_COMPLETED만 있음 */
  mealPlanId: number | null;
  /** 읽은 알림. 흐린 글자(text/disabled)로 보인다 */
  read: boolean;
  /** ISO 날짜·시각 */
  createdAt: string;
};

export type NotificationGroup = { label: string; items: NotificationItem[] };

/** API 44 응답 한 줄을 화면 값으로 바꾼다. mealPlanId가 없으면 null */
export function toNotificationItem(
  item: components["schemas"]["NotificationResponse"],
): NotificationItem {
  return {
    id: item.id,
    type: item.type,
    message: item.message,
    mealPlanId: item.mealPlanId ?? null,
    read: item.read,
    createdAt: item.createdAt,
  };
}

/** 최신순 목록을 "오늘", "1일 전", "2일 전" … 묶음으로 나눈다(순서 유지) */
export function groupByDay(items: readonly NotificationItem[], now: Date): NotificationGroup[] {
  const groups: NotificationGroup[] = [];
  for (const item of items) {
    const label = formatDaysAgo(item.createdAt, now);
    const last = groups.at(-1);
    if (last?.label === label) last.items.push(item);
    else groups.push({ label, items: [item] });
  }
  return groups;
}

/**
 * 누르면 갈 곳(domain-rules 6). 소비기한 알림은 읽음 처리만 한다.
 * 식단표 완성은 p5에서 그 식단표 시작일, 실패는 식단표 생성 설정.
 * p5는 ?mealPlanId=로 지난달~다다음달 달력에서 그 식단표를 찾아 시작일을 연다(못 찾으면 오늘).
 * 저장하지 않은 레시피 만료 전날(#683)은 저장 목록의 「저장하지 않은 글」 필터로 간다.
 */
export function getNotificationHref(item: NotificationItem): string | null {
  if (item.type === "MEAL_PLAN_COMPLETED" && item.mealPlanId !== null) {
    return `/user/meal-plan/calendar?mealPlanId=${item.mealPlanId}`;
  }
  if (item.type === "MEAL_PLAN_FAILED") return "/user/meal-plan/meal-plans/new";
  if (item.type === "RECIPE_EXPIRING") return "/user/recipe/saved-recipes?filter=UNSAVED";
  return null;
}

/**
 * 마크업 확인용 값(피그마 p6-알람과 같은 문구 + 식단표 알림 3개, 그중 하나는 긴 완성 알림). 미리보기(app/dev)에서만 쓴다.
 * 읽음은 피그마처럼 오늘은 모두 안 읽음, 1일 전은 두 번째부터, 2일 전은 모두 읽음
 */
export function createSampleNotifications(now: Date): NotificationItem[] {
  const at = (daysAgo: number, hour: number) =>
    dayjs(now).subtract(daysAgo, "day").hour(hour).minute(0).second(0).toISOString();
  return [
    {
      // 재료가 부족해 일부 일수만 만든 완성 알림: 세 문장이 이어지는 긴 알림(domain-rules 5, 문구는 제안). 줄바꿈 확인용
      id: 8,
      type: "MEAL_PLAN_COMPLETED",
      message:
        "11월 24일부터 3일 치 식단표가 완성됐어요. 재료가 부족해 3일 치만 만들었어요. 부족한 재료 4개를 장바구니에 담았어요",
      mealPlanId: 13,
      read: false,
      createdAt: at(0, 10),
    },
    {
      id: 7,
      type: "MEAL_PLAN_COMPLETED",
      message: "11월 24일부터 5일 치 식단표가 완성됐어요",
      mealPlanId: 12,
      read: false,
      createdAt: at(0, 9),
    },
    {
      id: 9,
      type: "RECIPE_EXPIRING",
      message: "저장하지 않은 레시피 2개가 내일 사라져요. 필요한 레시피는 저장해 주세요",
      mealPlanId: null,
      read: false,
      createdAt: at(0, 9),
    },
    {
      id: 6,
      type: "EXPIRY_SOON",
      message: "우유의 소비기한이 얼마 남지 않았어요. 제품의 포장지에서 사용 기한을 확인해 주세요",
      mealPlanId: null,
      read: false,
      createdAt: at(0, 9),
    },
    {
      id: 5,
      type: "EXPIRED",
      message: "기한이 지난 재료 2개가 있어요. 냉장고를 확인해 주세요",
      mealPlanId: null,
      read: false,
      createdAt: at(0, 9),
    },
    {
      id: 4,
      type: "EXPIRY_SOON",
      message: "우유의 소비기한이 얼마 남지 않았어요. 제품의 포장지에서 사용 기한을 확인해 주세요",
      mealPlanId: null,
      read: false,
      createdAt: at(1, 9),
    },
    {
      id: 3,
      type: "MEAL_PLAN_FAILED",
      message:
        "식단표를 만들지 못했어요. 잠시 후 다시 만들어 주세요. 생성 횟수는 차감되지 않았어요",
      mealPlanId: null,
      read: true,
      createdAt: at(1, 9),
    },
    {
      id: 2,
      type: "EXPIRY_SOON",
      message: "만두의 소비기한이 얼마 남지 않았어요. 제품의 포장지에서 사용 기한을 확인해 주세요",
      mealPlanId: null,
      read: true,
      createdAt: at(2, 9),
    },
    {
      id: 1,
      type: "EXPIRED",
      message: "기한이 지난 재료 2개가 있어요. 냉장고를 확인해 주세요",
      mealPlanId: null,
      read: true,
      createdAt: at(2, 9),
    },
  ];
}
