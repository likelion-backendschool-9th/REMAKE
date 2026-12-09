// 계정(예전 이름 설정) > 사이트맵 드로워(피그마 p1.3-사이트맵 드로워 6408:6278)의 목록. 주소는 blueprint §4 화면 표를 따른다.
// "Remake about us"(About us 팀 소개)는 안내 묶음 맨 아래에 둔다(2026-12-05 결정대로 주소가 정해져 추가).

import { PRIVACY_POLICY_PATH, TERMS_OF_SERVICE_PATH } from "@/lib/legal/paths";
import {
  ABOUT_US_HREF,
  MY_RECIPES_HREF,
  NOTIFICATIONS_HREF,
  SETTINGS_HREF,
  SUBSCRIPTION_HREF,
} from "@/lib/navigation";

export type SitemapLink = { label: string; href: string };

/** 묶음(여닫는 머리 + 화면 행) 또는 화면 하나뿐인 카드(장바구니·알림) */
export type SitemapEntry =
  | { kind: "group"; title: string; links: readonly SitemapLink[] }
  | { kind: "link"; link: SitemapLink };

export const SITEMAP: readonly SitemapEntry[] = [
  {
    kind: "group",
    title: "냉장고",
    links: [
      { label: "냉장고", href: "/user/fridge/ingredients" },
      { label: "재료 추가", href: "/user/fridge/ingredients/new" },
    ],
  },
  {
    kind: "group",
    title: "영수증",
    links: [
      { label: "영수증", href: "/user/receipt/receipts" },
      { label: "영수증 스캔", href: "/user/receipt/scan" },
      { label: "나의 소비", href: "/user/receipt/patterns" },
    ],
  },
  {
    kind: "group",
    title: "레시피",
    links: [
      { label: "레시피", href: "/user/recipe/saved-recipes" },
      { label: "커스텀 레시피", href: "/user/recipe/custom" },
      { label: "이번 주 인기 레시피", href: "/user/recipe/shared-recipes" },
    ],
  },
  {
    kind: "group",
    title: "식단표",
    links: [
      { label: "식단표", href: "/user/meal-plan/calendar" },
      { label: "식단표 만들기", href: "/user/meal-plan/meal-plans/new" },
    ],
  },
  { kind: "link", link: { label: "장바구니", href: "/user/cart/cart-items" } },
  { kind: "link", link: { label: "알림", href: NOTIFICATIONS_HREF } },
  {
    kind: "group",
    title: "계정",
    links: [
      { label: "계정", href: SETTINGS_HREF },
      { label: "나의 레시피", href: MY_RECIPES_HREF },
      { label: "가구원 수", href: "/user/setting/household" },
      { label: "알레르기 관리", href: "/user/setting/excluded-ingredients" },
      { label: "프리미엄 이용권", href: SUBSCRIPTION_HREF },
    ],
  },
  {
    kind: "group",
    title: "안내",
    links: [
      { label: "이용약관", href: TERMS_OF_SERVICE_PATH },
      { label: "개인정보 처리방침", href: PRIVACY_POLICY_PATH },
      { label: "Remake about us", href: ABOUT_US_HREF },
    ],
  },
];
