// 프론트(CLIENT)에서 보내는 이벤트 45개와 이벤트마다 보낼 수 있는 속성(docs/agent/spec/events.md, 백엔드 EventName과 같음).
// SERVER 이벤트(OCR·AI 결과, 저장, 장바구니 담기 등)는 여기 없다. 같은 행동을 프론트에서 또 보내지 않는다.
// 속성은 코드·개수·참거짓만 둔다. 이메일·이름·재료명·알레르기명·레시피 내용·자유 입력은 타입에도 없다.
// 바꾸려면 이벤트 정의서를 먼저 고치고 백엔드 EventName과 함께 맞춘다.

import type { CategoryCode } from "@/lib/ingredients";

import type { ScreenCode } from "./screens";

type None = Record<never, never>;
type EditField = "name" | "category" | "storage" | "amount" | "expiration" | "price";
type RecipeMode = "quick" | "custom";
type DateRelation = "past" | "today" | "future";

/** 이벤트 이름 → 속성. 값이 없을 수 있는 속성(?)은 없으면 빼고 보낸다 */
export type ClientEventProperties = {
  // 공통
  app_opened: { entry_source: "direct" | "shortcut" | "link"; is_standalone: boolean };
  /** previous_screen: 앱을 열고 첫 화면이면 없음 */
  screen_viewed: { screen_name: ScreenCode; previous_screen?: ScreenCode };
  /** error_code: errors.md 코드 그대로. http_status: 서버 응답이 없으면(오프라인·타임아웃) 없음 */
  error_shown: { error_code: string; http_status?: number; screen_name?: ScreenCode };
  // 로그인·온보딩·설정
  login_started: { provider: "kakao" | "naver" | "google"; is_recent_provider: boolean };
  onboarding_step_completed: { onboarding_step: "household" | "allergy" };
  /** new_value_bool: 가구원 수처럼 숫자 설정이면 없음 */
  setting_changed: {
    setting_key: "household_size" | "recipe_supplement" | "notification";
    new_value_bool?: boolean;
  };
  excluded_ingredients_updated: { excluded_count: number };
  logout_confirmed: None;
  // 구독
  subscription_checkout_started: None;
  // 냉장고
  fridge_list_viewed: {
    total_count: number;
    danger_count: number;
    soon_count: number;
    ok_count: number;
  };
  /** filter_value: DANGER/SOON/OK, FRIDGE/FREEZER/PANTRY, 카테고리 코드(대문자) */
  fridge_filter_applied: { filter_type: "status" | "location" | "category"; filter_value: string };
  ingredient_add_started: { add_source: "manual" | "receipt" | "cart" };
  ingredient_edited: { edit_field: EditField };
  ingredient_deleted: { category_code: CategoryCode };
  // 영수증
  receipt_scan_started: { scan_method: "camera" | "upload" };
  receipt_item_edited: { item_index: number; edit_field: EditField };
  receipt_item_added_manually: None;
  receipt_result_abandoned: {
    ocr_item_count: number;
    edited_item_count: number;
    deleted_item_count: number;
    added_item_count: number;
  };
  receipt_list_viewed: { month_offset: number; has_comparison: boolean };
  receipt_detail_viewed: None;
  receipt_deleted: None;
  consumption_pattern_viewed: { month_offset: number };
  // AI 레시피
  recipe_generate_started: {
    recipe_mode: RecipeMode;
    servings: number;
    option_count: number;
    supplement_enabled: boolean;
  };
  recipe_regenerated: { recipe_mode: RecipeMode };
  recipe_detail_viewed: { recipe_id: number; detail_origin: "saved" | "meal_plan" };
  recipe_unsaved: { save_source: "own" | "shared" };
  recipe_favorited: { is_favorite: boolean };
  recipe_saved_list_viewed: {
    saved_count: number;
    list_filter: "all" | "favorite" | "available";
    list_sort: "saved_desc" | "saved_asc";
  };
  step_play_started: { recipe_id: number };
  cook_deduct_viewed: { recipe_id: number; deduct_item_count: number };
  cook_feedback_answered: { recipe_id: number; recommended: boolean };
  // 식단표
  meal_plan_setup_viewed: { remaining_quota: number };
  meal_plan_generate_started: {
    meal_purpose: "balanced" | "diet" | "high_protein" | "simple" | "saving";
    meal_type_count: number;
    servings: number;
    start_offset_days: number;
  };
  meal_calendar_viewed: { month_offset: number; has_plan: boolean };
  meal_day_viewed: { date_relation: DateRelation; slot_count: number };
  meal_slot_opened: { meal_type: "breakfast" | "lunch" | "dinner"; date_relation: DateRelation };
  meal_plan_overlap_answered: { overlap_day_count: number; overlap_choice: "overwrite" | "cancel" };
  // 장바구니
  cart_viewed: { item_count: number };
  cart_amount_changed: None;
  cart_items_deleted: { deleted_count: number; was_select_all: boolean };
  // 알림
  notification_banner_clicked: { unread_count: number };
  notification_list_viewed: { unread_count: number };
  // 공유
  ranking_viewed: {
    ranking_view: "top3" | "full";
    ranking_sort: "popular" | "latest";
    query_used: boolean;
  };
  shared_recipe_viewed: {
    shared_recipe_id: number;
    view_from: "top3" | "ranking" | "search";
    rank_bucket: "1-3" | "4-10" | "11-100" | "none";
  };
  shared_write_started: { recipe_id: number };
};

export type ClientEventName = keyof ClientEventProperties;

/**
 * 이벤트마다 보낼 수 있는 속성 키(실행 중에 거르는 데 쓴다). 여기 없는 키·이름은 큐에 넣기 전에 버린다.
 * 위 타입과 키가 하나라도 다르면 아래 CatalogMatches에서 타입 오류가 난다.
 */
export const CLIENT_EVENT_KEYS = {
  app_opened: ["entry_source", "is_standalone"],
  screen_viewed: ["screen_name", "previous_screen"],
  error_shown: ["error_code", "http_status", "screen_name"],
  login_started: ["provider", "is_recent_provider"],
  onboarding_step_completed: ["onboarding_step"],
  setting_changed: ["setting_key", "new_value_bool"],
  excluded_ingredients_updated: ["excluded_count"],
  logout_confirmed: [],
  subscription_checkout_started: [],
  fridge_list_viewed: ["total_count", "danger_count", "soon_count", "ok_count"],
  fridge_filter_applied: ["filter_type", "filter_value"],
  ingredient_add_started: ["add_source"],
  ingredient_edited: ["edit_field"],
  ingredient_deleted: ["category_code"],
  receipt_scan_started: ["scan_method"],
  receipt_item_edited: ["item_index", "edit_field"],
  receipt_item_added_manually: [],
  receipt_result_abandoned: [
    "ocr_item_count",
    "edited_item_count",
    "deleted_item_count",
    "added_item_count",
  ],
  receipt_list_viewed: ["month_offset", "has_comparison"],
  receipt_detail_viewed: [],
  receipt_deleted: [],
  consumption_pattern_viewed: ["month_offset"],
  recipe_generate_started: ["recipe_mode", "servings", "option_count", "supplement_enabled"],
  recipe_regenerated: ["recipe_mode"],
  recipe_detail_viewed: ["recipe_id", "detail_origin"],
  recipe_unsaved: ["save_source"],
  recipe_favorited: ["is_favorite"],
  recipe_saved_list_viewed: ["saved_count", "list_filter", "list_sort"],
  step_play_started: ["recipe_id"],
  cook_deduct_viewed: ["recipe_id", "deduct_item_count"],
  cook_feedback_answered: ["recipe_id", "recommended"],
  meal_plan_setup_viewed: ["remaining_quota"],
  meal_plan_generate_started: ["meal_purpose", "meal_type_count", "servings", "start_offset_days"],
  meal_calendar_viewed: ["month_offset", "has_plan"],
  meal_day_viewed: ["date_relation", "slot_count"],
  meal_slot_opened: ["meal_type", "date_relation"],
  meal_plan_overlap_answered: ["overlap_day_count", "overlap_choice"],
  cart_viewed: ["item_count"],
  cart_amount_changed: [],
  cart_items_deleted: ["deleted_count", "was_select_all"],
  notification_banner_clicked: ["unread_count"],
  notification_list_viewed: ["unread_count"],
  ranking_viewed: ["ranking_view", "ranking_sort", "query_used"],
  shared_recipe_viewed: ["shared_recipe_id", "view_from", "rank_bucket"],
  shared_write_started: ["recipe_id"],
} as const satisfies { [E in ClientEventName]: readonly (keyof ClientEventProperties[E])[] };

/** 타입에는 있는데 CLIENT_EVENT_KEYS에 빠진 속성(없어야 한다) */
type MissingKeys = {
  [E in ClientEventName]: Exclude<
    keyof ClientEventProperties[E],
    (typeof CLIENT_EVENT_KEYS)[E][number]
  >;
}[ClientEventName];

/** 빠진 속성이 있으면 이 타입이 오류를 낸다 */
export type CatalogMatches = [MissingKeys] extends [never] ? true : never;
const catalogMatches: CatalogMatches = true;
void catalogMatches;

export function isClientEventName(name: string): name is ClientEventName {
  return Object.hasOwn(CLIENT_EVENT_KEYS, name);
}
