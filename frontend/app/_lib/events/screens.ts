// 화면 코드 41개(docs/agent/spec/events.md "Screen codes", 백엔드 Screen enum과 같음).
// 이벤트의 screen·screen_name·previous_screen과 API 요청 헤더 X-Screen에 쓴다. 바꾸려면 이벤트 정의서를 먼저 고친다.

export const SCREEN_CODES = [
  // 공통
  "splash",
  "login",
  "onboarding_household",
  "onboarding_allergy",
  "notification_list",
  // 설정
  "setting_main",
  "logout_modal",
  "setting_household",
  "setting_allergy",
  "account_delete_modal",
  "account_delete_code",
  "subscription_manage",
  // 냉장고
  "fridge_list",
  "ingredient_consume",
  "ingredient_edit",
  "ingredient_add",
  // 영수증
  "receipt_list",
  "receipt_scan",
  "receipt_loading",
  "receipt_scan_error",
  "receipt_result",
  "receipt_item_edit",
  "receipt_item_add",
  "receipt_detail",
  "receipt_pattern",
  // 레시피
  "recipe_home",
  "recipe_create",
  "recipe_custom",
  "recipe_loading",
  "recipe_generate_error",
  "recipe_result",
  "recipe_detail",
  "cook_deduct",
  // 공유
  "shared_write",
  "recipe_ranking",
  "shared_detail",
  "shared_report",
  // 식단표
  "meal_plan_calendar",
  "meal_plan_setup",
  "meal_plan_overlap_modal",
  // 장바구니
  "cart_list",
] as const;

export type ScreenCode = (typeof SCREEN_CODES)[number];

/**
 * 주소로 정해지는 화면 29개(blueprint §4 라우트). 나머지 12개는 모달·시트·화면 안 상태라 주소가 없고,
 * 그 화면이 useScreen 훅으로 알린다: splash, logout_modal, account_delete_modal, ingredient_consume,
 * receipt_scan, receipt_loading, receipt_scan_error, recipe_create, recipe_loading, recipe_generate_error,
 * shared_report, meal_plan_overlap_modal.
 * 화면 코드가 없는 주소(버린 식재료 금액, 오프라인, 어드민, 개발 미리보기)는 화면 이벤트를 남기지 않는다.
 * 같은 모양의 주소가 겹치면 위의 것이 먼저다(shared-recipes/new가 [id]보다 위).
 */
const ROUTE_SCREENS: readonly (readonly [RegExp, ScreenCode])[] = [
  [/^\/public\/auth\/login$/, "login"],
  [/^\/user\/onboarding\/household$/, "onboarding_household"],
  [/^\/user\/onboarding\/allergies$/, "onboarding_allergy"],
  [/^\/user\/notification\/notifications$/, "notification_list"],
  [/^\/user\/setting\/profile$/, "setting_main"],
  [/^\/user\/setting\/household$/, "setting_household"],
  [/^\/user\/setting\/excluded-ingredients$/, "setting_allergy"],
  [/^\/user\/setting\/account-deletion$/, "account_delete_code"],
  [/^\/user\/setting\/subscription$/, "subscription_manage"],
  [/^\/user\/fridge\/ingredients$/, "fridge_list"],
  [/^\/user\/fridge\/ingredients\/new$/, "ingredient_add"],
  [/^\/user\/fridge\/ingredients\/[^/]+\/edit$/, "ingredient_edit"],
  [/^\/user\/receipt\/receipts$/, "receipt_list"],
  [/^\/user\/receipt\/receipts\/[^/]+$/, "receipt_detail"],
  [/^\/user\/receipt\/scan$/, "receipt_scan"],
  [/^\/user\/receipt\/scan\/result$/, "receipt_result"],
  [/^\/user\/receipt\/scan\/items\/new$/, "receipt_item_add"],
  [/^\/user\/receipt\/scan\/items\/[^/]+\/edit$/, "receipt_item_edit"],
  [/^\/user\/receipt\/patterns$/, "receipt_pattern"],
  [/^\/user\/recipe\/saved-recipes$/, "recipe_home"],
  [/^\/user\/recipe\/custom$/, "recipe_custom"],
  [/^\/user\/recipe\/results\/[^/]+$/, "recipe_result"],
  [/^\/user\/recipe\/recipes\/[^/]+$/, "recipe_detail"],
  [/^\/user\/recipe\/recipes\/[^/]+\/cook$/, "cook_deduct"],
  [/^\/user\/recipe\/shared-recipes$/, "recipe_ranking"],
  [/^\/user\/recipe\/shared-recipes\/new$/, "shared_write"],
  [/^\/user\/recipe\/shared-recipes\/[^/]+$/, "shared_detail"],
  [/^\/user\/meal-plan\/calendar$/, "meal_plan_calendar"],
  [/^\/user\/meal-plan\/meal-plans\/new$/, "meal_plan_setup"],
  [/^\/user\/cart\/cart-items$/, "cart_list"],
];

/** 주소("/user/fridge/ingredients") → 화면 코드("fridge_list"). 화면 코드가 없는 주소면 null */
export function screenFromPathname(pathname: string): ScreenCode | null {
  const path = pathname.length > 1 ? pathname.replace(/\/+$/, "") : pathname;
  return ROUTE_SCREENS.find(([pattern]) => pattern.test(path))?.[1] ?? null;
}
