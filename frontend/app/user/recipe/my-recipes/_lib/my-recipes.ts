// 나의 레시피(p1.3.6) 값. 전체·즐겨찾기 탭은 API 33(저장한 레시피), 공유 탭은 내 공유 글 목록(GET /user/shared-recipes/mine).

import type { MySharedRecipeItem } from "@/lib/queries/shared-recipes";

import type { SavedRecipeList } from "../../_lib/saved-recipe-list";

/** 탭 3개(피그마 6570-6568 전체, 6570-6752 공유, 6570-6896 즐겨찾기). URL ?tab=에 두고 전체가 기본이다 */
export const MY_RECIPE_TAB_VALUES = ["all", "shared", "favorite"] as const;
export type MyRecipeTab = (typeof MY_RECIPE_TAB_VALUES)[number];

export const MY_RECIPE_TAB_LABEL: Record<MyRecipeTab, string> = {
  all: "전체 레시피",
  shared: "공유 레시피",
  favorite: "즐겨찾기",
};

/** 목록 위 제목("전체 레시피 3"). 즐겨찾기 탭만 탭 이름과 다르다 */
export const MY_RECIPE_LIST_TITLE: Record<MyRecipeTab, string> = {
  all: "전체 레시피",
  shared: "공유 레시피",
  favorite: "즐겨찾기 레시피",
};

/** 빈 목록 문구(피그마 없음, 레시피 홈 저장 목록 빈 문구와 맞춤) */
export const MY_RECIPE_EMPTY_MESSAGE: Record<MyRecipeTab, string> = {
  all: "레시피를 추가해 주세요",
  shared: "공유한 레시피가 없어요",
  favorite: "즐겨찾기한 레시피가 없어요",
};

/**
 * 공유 탭 카드 한 장(GET /user/shared-recipes/mine content[]).
 * 운영자가 숨긴 글은 제목·사진이 null일 수 있다. 재료 요약은 아직 이 API에 없어 미리보기에서만 넘긴다(#701에서 API에 추가)
 */
export type MySharedRecipeCard = Pick<MySharedRecipeItem, "id" | "status"> & {
  title: string | null;
  imageUrl: string | null;
  ingredientSummary?: string;
  extraIngredientCount?: number;
};

export type MySharedRecipeCardList = {
  /** 삭제한 글을 뺀 내 공유 글 수 */
  totalCount: number;
  content: MySharedRecipeCard[];
};

/** 미리보기용(피그마 p1.3.6-설정-나의 레시피-전체). 둘째 줄은 저장하지 않은 레시피다 */
export const SAMPLE_MY_RECIPES: SavedRecipeList = {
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
      favorite: true,
      saved: true,
    },
  ],
};

/** 미리보기용(피그마 p1.3.6-설정-나의 레시피-공유). 레시피 홈 금주의 레시피 샘플 사진을 쓴다 */
export const SAMPLE_MY_SHARED_CARDS: MySharedRecipeCardList = {
  totalCount: 4,
  content: [
    {
      id: 101,
      status: "VISIBLE",
      title: "핫 치킨 치즈 포케",
      imageUrl: "/images/recipe/sample-poke.webp",
      ingredientSummary: "미역 · 냉동 만두",
      extraIngredientCount: 3,
    },
    {
      id: 102,
      status: "VISIBLE",
      title: "계란 올리브 샌드위치",
      imageUrl: "/images/recipe/sample-sandwich.webp",
      ingredientSummary: "토스트 · 계란",
      extraIngredientCount: 3,
    },
    {
      id: 103,
      status: "VISIBLE",
      title: "오픈! 전남친 토스트",
      imageUrl: "/images/recipe/sample-toast.webp",
      ingredientSummary: "토스트 · 계란",
      extraIngredientCount: 3,
    },
    {
      id: 104,
      status: "VISIBLE",
      title: "토마토 스프",
      imageUrl: "/images/recipe/sample-rank-soup.webp",
      ingredientSummary: "토마토 · 바질",
      extraIngredientCount: 3,
    },
  ],
};
