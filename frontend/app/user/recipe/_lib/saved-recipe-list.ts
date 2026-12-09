// 저장한 레시피 목록(API 33) 값. 레시피 홈(p4.1) 저장 목록과 나의 레시피(p1.3.6)가 같이 쓴다.

import type { ClientEventProperties } from "@/lib/events";
import type { SavedRecipesPageData } from "@/lib/queries/recipes";

/** API 33 sort */
export type SavedRecipeSort = "SAVED_DESC" | "SAVED_ASC";

/**
 * "레시피 정렬" 시트 항목(피그마 p4.1-레시피-레시피 정렬 6536-7819, p1.3.6 정렬 바텀 시트 6571-7068).
 * API 33 sort와 같은 값이고 최신 저장순이 기본이다. 피그마의 "전체" 항목은 빼고 최신 저장순을 기본으로 둔다(12/8 결정)
 */
export const SAVED_LIST_SORT_VALUES = [
  "SAVED_DESC",
  "SAVED_ASC",
] as const satisfies readonly SavedRecipeSort[];
export type SavedListSort = (typeof SAVED_LIST_SORT_VALUES)[number];

export const SAVED_LIST_SORT_LABEL: Record<SavedListSort, string> = {
  SAVED_DESC: "최신 저장순",
  SAVED_ASC: "오래된 순",
};

/** 저장한 레시피 한 줄(API 33 content[]) */
export type SavedRecipeRow = {
  recipeId: number;
  title: string;
  ingredientSummary: string;
  extraIngredientCount: number;
  favorite: boolean;
  /** false면 생성 뒤 3일 동안만 목록에 남는 저장하지 않은 레시피(이름 옆 "저장되지 않은 레시피" 태그, #681) */
  saved: boolean;
};

/** 저장한 레시피 목록(API 33) */
export type SavedRecipeList = {
  /** 전체 보기의 레시피 개수("사용자 레시피 N", 필터와 무관) */
  totalCount: number;
  content: SavedRecipeRow[];
};

/** 별을 눌러 즐겨찾기를 켜고 끌 레시피(저장 목록 줄과 공유한 글 줄의 원본 레시피) */
export type FavoriteTarget = { recipeId: number; favorite: boolean };

/** API 33 페이지 응답 배열을 화면 목록 값으로 합친다(페이지 경계 중복 recipeId는 한 번만 남긴다) */
export function toSavedRecipeList(pages: readonly SavedRecipesPageData[]): SavedRecipeList {
  const seen = new Set<number>();
  const content: SavedRecipeRow[] = [];
  for (const page of pages) {
    for (const item of page.content) {
      if (seen.has(item.recipeId)) continue;
      seen.add(item.recipeId);
      content.push({
        recipeId: item.recipeId,
        title: item.title,
        ingredientSummary: item.ingredientSummary,
        extraIngredientCount: item.extraIngredientCount,
        favorite: item.favorite,
        saved: item.saved,
      });
    }
  }
  return {
    totalCount: pages[0]?.totalCount ?? 0,
    content,
  };
}

/** E46 list_sort 값(소문자 계약) */
export function toSavedListSortEventValue(
  sort: SavedRecipeSort,
): ClientEventProperties["recipe_saved_list_viewed"]["list_sort"] {
  return sort === "SAVED_ASC" ? "saved_asc" : "saved_desc";
}
