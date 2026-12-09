// 레시피 메인(p4.1) 값. API 49(금주의 레시피 TOP 3)·API 33(저장한 레시피) 응답 모양을 따른다.
// 순위·재료 요약은 서버가 정해 준다. 저장 목록 아래 "공유한 글" 보기는 내 공유 글 목록(GET /user/shared-recipes/mine)을 쓴다.

import type { ClientEventProperties } from "@/lib/events";
import type { MySharedRecipeItem } from "@/lib/queries/shared-recipes";

import type { SavedRecipeList } from "../../_lib/saved-recipe-list";

// 정렬·저장 목록 줄 값은 나의 레시피(p1.3.6)와 같이 쓰려고 레시피 영역 공용(_lib/saved-recipe-list)으로 옮겼다
export {
  type FavoriteTarget,
  SAVED_LIST_SORT_LABEL,
  SAVED_LIST_SORT_VALUES,
  type SavedListSort,
  type SavedRecipeList,
  type SavedRecipeRow,
  type SavedRecipeSort,
  toSavedListSortEventValue,
  toSavedRecipeList,
} from "../../_lib/saved-recipe-list";

/** 금주의 레시피 카드 한 장(API 49). 순위 변동은 보여 주지 않는다(domain-rules 7) */
export type WeeklyTopItem = {
  rank: number;
  /** 공유 글 ID */
  id: number;
  title: string;
  /** 공유 사진 주소(/api/v1/user/shared-recipe-photos/{id}, 로그인 쿠키 필요) */
  imageUrl: string;
  ingredientSummary: string;
  extraIngredientCount: number;
};

/** API 33 filter. 화면은 "바로 가능"(AVAILABLE)을 쓰지 않는다(12/3 피그마에서 칩 삭제) */
export type SavedRecipeFilter = "ALL" | "FAVORITE" | "AVAILABLE" | "UNSAVED";

/**
 * "레시피 필터" 시트 항목(피그마 p4.1-레시피-레시피 필터 6536-7679). 전체가 기본이다.
 * 전체·즐겨찾기는 API 33 거르기, 공유한 글은 내 공유 글 목록, 저장하지 않은 글은 생성 뒤 3일 동안 남는 레시피(#681)
 */
export const SAVED_LIST_FILTER_VALUES = ["ALL", "FAVORITE", "SHARED", "UNSAVED"] as const;
export type SavedListFilter = (typeof SAVED_LIST_FILTER_VALUES)[number];

export const SAVED_LIST_FILTER_LABEL: Record<SavedListFilter, string> = {
  ALL: "전체",
  FAVORITE: "즐겨찾기",
  SHARED: "공유한 글",
  UNSAVED: "저장하지 않은 글",
};

/**
 * 내가 공유한 글 한 줄(GET /user/shared-recipes/mine content[]).
 * favorite은 원본 레시피(recipeId)의 즐겨찾기이고, 원본을 저장 목록에 두지 않았으면 null(꺼진 별, 누르면 저장과 함께 켬 #671)
 */
export type MySharedRecipeRow = Pick<
  MySharedRecipeItem,
  "id" | "recipeId" | "title" | "status" | "sharedAt" | "favorite"
>;

/** 내가 공유한 글 목록. totalCount는 삭제한 글을 뺀 전체 개수 */
export type MySharedRecipeList = {
  totalCount: number;
  content: MySharedRecipeRow[];
};

/** E46 list_filter 값(소문자 계약). 저장하지 않은 글(UNSAVED) 보기에서는 E46을 보내지 않는다 */
export function toSavedListFilterEventValue(
  filter: Exclude<SavedRecipeFilter, "UNSAVED">,
): ClientEventProperties["recipe_saved_list_viewed"]["list_filter"] {
  if (filter === "FAVORITE") return "favorite";
  if (filter === "AVAILABLE") return "available";
  return "all";
}

/** 미리보기용(피그마 p4.1 문구). 실제 라우트에서는 쓰지 않는다 */
export const SAMPLE_WEEKLY_TOP: WeeklyTopItem[] = [
  {
    rank: 1,
    id: 101,
    title: "핫 치킨 치즈 포케",
    imageUrl: "/images/recipe/sample-poke.webp",
    ingredientSummary: "미역 · 냉동 만두",
    extraIngredientCount: 3,
  },
  {
    rank: 2,
    id: 102,
    title: "계란 올리브 샌드위치",
    imageUrl: "/images/recipe/sample-sandwich.webp",
    ingredientSummary: "토스트 · 계란",
    extraIngredientCount: 3,
  },
  {
    rank: 3,
    id: 103,
    title: "오픈! 전남친 토스트",
    imageUrl: "/images/recipe/sample-toast.webp",
    ingredientSummary: "토스트 · 계란",
    extraIngredientCount: 3,
  },
];

/**
 * 미리보기용(피그마 p4.1 6535-7513). 재료 요약은 서버 규칙대로 앞 3개 + 나머지 개수.
 * 둘째 줄은 저장하지 않은 레시피("저장되지 않은 레시피" 태그)다
 */
export const SAMPLE_SAVED_RECIPES: SavedRecipeList = {
  totalCount: 3,
  content: [
    {
      recipeId: 31,
      title: "떡만두 미역국",
      ingredientSummary: "미역 · 냉동 만두 · 계란",
      extraIngredientCount: 1,
      favorite: true,
      saved: true,
    },
    {
      recipeId: 32,
      title: "양송이 크림 파스타",
      ingredientSummary: "양송이 · 생크림 · 파스타면",
      extraIngredientCount: 2,
      favorite: false,
      saved: false,
    },
    {
      recipeId: 33,
      title: "고추장 양배추 찜",
      ingredientSummary: "양배추 · 고추장 · 돼지고기",
      extraIngredientCount: 1,
      favorite: false,
      saved: true,
    },
  ],
};

/** 미리보기용 내 공유 글. 운영자가 숨긴 글은 제목이 없을 수 있다 */
export const SAMPLE_MY_SHARED_RECIPES: MySharedRecipeList = {
  totalCount: 3,
  content: [
    {
      id: 201,
      recipeId: 301,
      title: "참치 칠리 치즈 포케",
      status: "VISIBLE",
      sharedAt: "2026-12-01T09:30:00+09:00",
      favorite: true,
    },
    {
      id: 202,
      recipeId: 302,
      title: "버섯 들깨 칼국수",
      status: "VISIBLE",
      sharedAt: "2026-11-27T19:10:00+09:00",
      favorite: false,
    },
    // 원본을 저장 목록에 두지 않은 글: 꺼진 별로 보이고 누르면 저장과 함께 즐겨찾기된다(#671)
    {
      id: 203,
      recipeId: 303,
      title: null,
      status: "HIDDEN",
      sharedAt: "2026-11-20T12:00:00+09:00",
      favorite: null,
    },
  ],
};
