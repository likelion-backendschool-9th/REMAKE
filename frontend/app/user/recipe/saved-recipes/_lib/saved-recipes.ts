// 레시피 메인(p4.1) 값. API 49(금주의 레시피 TOP 3)·API 33(저장한 레시피) 응답 모양을 따른다.
// 순위·재료 요약은 서버가 정해 준다. 저장 목록 아래 "공유한 글" 보기는 내 공유 글 목록(GET /user/shared-recipes/mine)을 쓴다.

import { dayjs } from "@/lib/dayjs";
import type { ClientEventProperties } from "@/lib/events";
import type { RecentRecipesData, SavedRecipesPageData } from "@/lib/queries/recipes";
import type { MySharedRecipeItem } from "@/lib/queries/shared-recipes";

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
export type SavedRecipeFilter = "ALL" | "FAVORITE" | "AVAILABLE";
/** API 33 sort */
export type SavedRecipeSort = "SAVED_DESC" | "SAVED_ASC";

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
 * "레시피 정렬" 시트 항목(피그마 p4.1-레시피-레시피 정렬 6536-7819). API 33 sort와 같은 값이고 최신 저장순이 기본이다.
 * 피그마의 "전체" 항목은 빼고 최신 저장순을 기본으로 둔다(12/8 결정)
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

/** 최근 생성한 미저장 레시피 한 줄(GET /user/recipes/recent items[]) */
export type RecentRecipeRow = RecentRecipesData["items"][number];

/** 최근 생성한 미저장 레시피 목록(3일 임시 보관) */
export type RecentRecipeList = RecentRecipesData;

/** 임시 보관 만료까지 남은 날짜 표기(KST 기준 오늘 날짜와 비교). 예: "2일 남음", "오늘 만료" */
export function formatRecentExpiryLabel(expiresAt: string, today: string): string {
  const daysLeft = dayjs(expiresAt.slice(0, 10)).diff(dayjs(today), "day");
  if (daysLeft <= 0) return "오늘 만료";
  return `${daysLeft}일 남음`;
}

/**
 * 내가 공유한 글 한 줄(GET /user/shared-recipes/mine content[]).
 * favorite은 원본 레시피(recipeId)의 즐겨찾기이고, 원본을 저장 목록에 두지 않았으면 null(꺼진 별, 누르면 저장과 함께 켬 #671)
 */
export type MySharedRecipeRow = Pick<
  MySharedRecipeItem,
  "id" | "recipeId" | "title" | "status" | "sharedAt" | "favorite"
>;

/** 별을 눌러 즐겨찾기를 켜고 끌 레시피(저장 목록 줄과 공유한 글 줄의 원본 레시피) */
export type FavoriteTarget = { recipeId: number; favorite: boolean };

/** 내가 공유한 글 목록. totalCount는 삭제한 글을 뺀 전체 개수 */
export type MySharedRecipeList = {
  totalCount: number;
  content: MySharedRecipeRow[];
};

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
        // 저장하지 않은 레시피를 함께 내려 주기 전(#681)의 응답에는 saved가 없고, 모두 저장한 레시피다
        saved: !("saved" in item) || item.saved !== false,
      });
    }
  }
  return {
    totalCount: pages[0]?.totalCount ?? 0,
    content,
  };
}

/** E46 list_filter 값(소문자 계약) */
export function toSavedListFilterEventValue(
  filter: SavedRecipeFilter,
): ClientEventProperties["recipe_saved_list_viewed"]["list_filter"] {
  if (filter === "FAVORITE") return "favorite";
  if (filter === "AVAILABLE") return "available";
  return "all";
}

/** E46 list_sort 값(소문자 계약) */
export function toSavedListSortEventValue(
  sort: SavedRecipeSort,
): ClientEventProperties["recipe_saved_list_viewed"]["list_sort"] {
  return sort === "SAVED_ASC" ? "saved_asc" : "saved_desc";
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

/** 미리보기용 최근 생성한 미저장 레시피(3일 임시 보관) */
export const SAMPLE_RECENT_RECIPES: RecentRecipeList = {
  retentionDays: 3,
  items: [
    {
      recipeId: 39,
      title: "매콤 돼지고기 김치두부볶음",
      ingredientSummary: "돼지고기 · 김치 · 두부",
      extraIngredientCount: 0,
      createdAt: "2026-12-07T15:08:00+09:00",
      expiresAt: "2026-12-10T15:08:00+09:00",
    },
    {
      recipeId: 38,
      title: "대파 계란 볶음밥",
      ingredientSummary: "계란 · 대파 · 간장",
      extraIngredientCount: 1,
      createdAt: "2026-12-05T11:20:00+09:00",
      expiresAt: "2026-12-08T11:20:00+09:00",
    },
  ],
};
