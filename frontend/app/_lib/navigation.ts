// 메인 헤더 상단 탭 5개와 설정 주소(blueprint §4). 냉장고·영수증·레시피·식단표·장바구니 화면이 같이 쓴다.

import type { TopTab } from "@/components/TopTabs/TopTabs";

/** 냉장고(첫 화면, app/_lib/auth/login-redirect의 HOME_PATH와 같은 주소). 상단 탭 첫 칸이고, 메인 헤더 로고도 이리로 간다 */
export const FRIDGE_HREF = "/user/fridge/ingredients";

export const MAIN_TABS: readonly TopTab[] = [
  { href: FRIDGE_HREF, label: "냉장고" },
  { href: "/user/receipt/receipts", label: "영수증" },
  { href: "/user/recipe/saved-recipes", label: "레시피" },
  { href: "/user/meal-plan/calendar", label: "식단표" },
  { href: "/user/cart/cart-items", label: "장바구니" },
];

export const SETTINGS_HREF = "/user/setting/profile";
export const NOTIFICATIONS_HREF = "/user/notification/notifications";
/** 프리미엄 안내·구독(p1.3.4). 횟수 소진 안내의 "구독 하기"가 이리로 간다 */
export const SUBSCRIPTION_HREF = "/user/setting/subscription";
/** 나의 레시피(p1.3.6). 계정 화면의 "나의 레시피"가 이리로 간다. 레시피 목록 부품을 같이 쓰려고 레시피 영역 아래에 둔다 */
export const MY_RECIPES_HREF = "/user/recipe/my-recipes";
/** About us 팀 소개(공개 페이지). 계정 화면 맨 아래 "Remake about us"가 이리로 간다 */
export const ABOUT_US_HREF = "/public/about/team";
