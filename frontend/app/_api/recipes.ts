// AI 레시피 생성·상세·저장 목록·저장·저장 취소·즐겨찾기의 타입·쿼리 키·요청 함수
// (API 28 POST /user/recipes/generate, 30 GET /user/recipes/{id},
// 33 GET /user/saved-recipes, 34 PUT /user/saved-recipes/{recipeId}, 35 DELETE /user/saved-recipes/{recipeId},
// 36 PUT /user/saved-recipes/{recipeId}/favorite, 37 DELETE /user/saved-recipes/{recipeId}/favorite).
// 여러 화면이 같이 쓰는 쿼리 훅은 app/_hooks/recipes.ts, 한 화면만 쓰는 요청(29 다시 받기, 31·32 요리)은 그 화면의 api.ts에 있다.
// 생성은 동기 응답(서버 최대 60초)이라 TIMEOUT_MS.ai(120초) fetch를 쓴다.
// 하루 횟수는 성공할 때만 차감되므로, 남은 횟수 캐시는 onSuccess에서 무효화한다. 실패 중에는 횟수 소진(429)일 때만 다시 받는다.

import type { MutationFilters, QueryClient } from "@tanstack/react-query";

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/api/client";
import { isApiError } from "@/api/errors";
import type { components } from "@/api/schema";
import type { ClientEventProperties } from "@/lib/events";

import { usageQuotaKeys } from "./usage-quotas";

export type RecipeDetailData = components["schemas"]["RecipeDetailResponse"];
export type GenerateRecipeRequestBody = components["schemas"]["GenerateRecipeRequest"];
export type CookPreviewItemData = components["schemas"]["CookPreviewItem"];
export type CookPreviewData = components["schemas"]["CookPreviewResponse"];
export type CookRequestItemData = components["schemas"]["CookRequestItem"];
export type CookRequestBody = components["schemas"]["CookRequest"];
export type CookResponseData = components["schemas"]["CookResponse"];
export type SavedRecipeItemData = components["schemas"]["SavedRecipeItemResponse"];
export type SavedRecipesPageData = components["schemas"]["SavedRecipesResponse"];
export type SaveRecipeResponseData = components["schemas"]["SaveRecipeResponse"];
export type FavoriteResponseData = components["schemas"]["FavoriteResponse"];
export type SavedRecipeFilterParam = "ALL" | "FAVORITE" | "AVAILABLE" | "UNSAVED";
export type SavedRecipeSortParam = "SAVED_DESC" | "SAVED_ASC";
/** E39·E42 `recipe_mode` 계약(소문자) */
export type RecipeGenerationMode = ClientEventProperties["recipe_generate_started"]["recipe_mode"];

export const SAVED_RECIPES_PAGE_SIZE = 20;

export type GenerateRecipeVariables = {
  /** 레시피 화면에서는 QUICK·CUSTOM만 쓴다(MEAL_PLAN은 식단표 전용) */
  body: Omit<GenerateRecipeRequestBody, "mode"> & { mode: "QUICK" | "CUSTOM" };
  /** 화면 이탈 시 진행 중인 AI 요청을 끊기 위한 취소 신호 */
  signal?: AbortSignal;
};

export type RegenerateRecipeVariables = {
  recipeId: number;
  /** 화면 이탈 시 진행 중인 AI 요청을 끊기 위한 취소 신호 */
  signal?: AbortSignal;
};

export type CookRecipeVariables = {
  recipeId: number;
  body: CookRequestBody;
};

export type SaveRecipeVariables = {
  recipeId: number;
};

export type UnsaveRecipeVariables = {
  recipeId: number;
};

export type ToggleFavoriteVariables = {
  recipeId: number;
  /** 바꾸려는 목표 상태(true=켜기 API 36, false=끄기 API 37) */
  favorite: boolean;
};

export const recipeKeys = {
  all: ["recipes"] as const,
  detail: (id: number) => ["recipes", "detail", id] as const,
  cookPreview: (id: number) => ["recipes", "cook-preview", id] as const,
  savedAll: () => ["recipes", "saved"] as const,
  savedList: (
    filter: SavedRecipeFilterParam,
    sort: SavedRecipeSortParam,
    size = SAVED_RECIPES_PAGE_SIZE,
  ) => ["recipes", "saved", "list", filter, sort, size] as const,
};

const aiFetch = createApiFetch(TIMEOUT_MS.ai);

// ===== 최근 생성 레시피의 모드 기억 =====
// 상세 응답에는 mode가 없어서, 결과 화면(/user/recipe/results/[id])에서 다시 받기를 누를 때
// E42 recipe_mode를 정확히 보내려고 생성 시점의 모드를 보관한다. 새로고침에도 남도록 sessionStorage에도 둔다.

const RECIPE_MODE_STORAGE_KEY = "remake:recipe-modes";
/** 보관 개수 상한(오래된 것부터 버림) */
const MAX_STORED_MODES = 30;

const recipeModes = new Map<number, RecipeGenerationMode>();
let restoredFromStorage = false;

function isRecipeMode(value: unknown): value is RecipeGenerationMode {
  return value === "quick" || value === "custom";
}

function restoreRecipeModes(): void {
  if (restoredFromStorage || typeof window === "undefined") return;
  restoredFromStorage = true;
  try {
    const raw = window.sessionStorage.getItem(RECIPE_MODE_STORAGE_KEY);
    if (!raw) return;
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return;
    for (const entry of parsed) {
      if (!Array.isArray(entry) || entry.length !== 2) continue;
      const [id, mode]: unknown[] = entry;
      // 메모리에 이미 있는 값(이번 탭에서 방금 만든 것)이 우선
      if (typeof id === "number" && isRecipeMode(mode) && !recipeModes.has(id)) {
        recipeModes.set(id, mode);
      }
    }
  } catch {
    // 저장소 접근 불가·깨진 값은 무시한다
  }
}

function persistRecipeModes(): void {
  if (typeof window === "undefined") return;
  try {
    window.sessionStorage.setItem(
      RECIPE_MODE_STORAGE_KEY,
      JSON.stringify(Array.from(recipeModes.entries())),
    );
  } catch {
    // 저장소를 못 쓰면 메모리 값만 쓴다
  }
}

export function setRecipeMode(recipeId: number, mode: RecipeGenerationMode): void {
  restoreRecipeModes();
  // 다시 넣어 가장 최근 항목으로 만든다(Map은 넣은 순서를 지킨다)
  recipeModes.delete(recipeId);
  recipeModes.set(recipeId, mode);
  while (recipeModes.size > MAX_STORED_MODES) {
    const oldest = recipeModes.keys().next();
    if (oldest.done) break;
    recipeModes.delete(oldest.value);
  }
  persistRecipeModes();
}

/** 이 탭에서 만든 레시피면 그때 모드, 아니면(저장 레시피 등) null */
export function getRecipeMode(recipeId: number): RecipeGenerationMode | null {
  restoreRecipeModes();
  return recipeModes.get(recipeId) ?? null;
}

// ===== 요청 =====

/** 레시피 상세(API 30) */
export async function fetchRecipeDetail(recipeId: number): Promise<RecipeDetailData> {
  return unwrap(
    await api.GET("/api/v1/user/recipes/{id}", {
      params: { path: { id: recipeId } },
    }),
  );
}

/** AI 레시피 생성(API 28) */
export async function generateRecipe(
  variables: GenerateRecipeVariables,
): Promise<RecipeDetailData> {
  return unwrap(
    await api.POST("/api/v1/user/recipes/generate", {
      body: variables.body,
      fetch: aiFetch,
      signal: variables.signal,
    }),
  );
}

/** 저장한 레시피 목록 한 페이지(API 33) */
export async function fetchSavedRecipesPage(params: {
  filter: SavedRecipeFilterParam;
  sort: SavedRecipeSortParam;
  page: number;
  size: number;
}): Promise<SavedRecipesPageData> {
  return unwrap(await api.GET("/api/v1/user/saved-recipes", { params: { query: params } }));
}

/** 내 레시피 저장(API 34) */
export async function saveRecipe(variables: SaveRecipeVariables): Promise<SaveRecipeResponseData> {
  return unwrap(
    await api.PUT("/api/v1/user/saved-recipes/{recipeId}", {
      params: { path: { recipeId: variables.recipeId } },
    }),
  );
}

/** 내 저장 레시피 취소(API 35) */
export async function unsaveRecipe(variables: UnsaveRecipeVariables) {
  return unwrap(
    await api.DELETE("/api/v1/user/saved-recipes/{recipeId}", {
      params: { path: { recipeId: variables.recipeId } },
    }),
  );
}

/** 저장 레시피 즐겨찾기 켜기(API 36)·끄기(API 37) */
export async function toggleRecipeFavorite(
  variables: ToggleFavoriteVariables,
): Promise<FavoriteResponseData> {
  const params = { path: { recipeId: variables.recipeId } };
  return unwrap(
    variables.favorite
      ? await api.PUT("/api/v1/user/saved-recipes/{recipeId}/favorite", { params })
      : await api.DELETE("/api/v1/user/saved-recipes/{recipeId}/favorite", { params }),
  );
}

// ===== 캐시 =====

/**
 * 서버가 횟수 소진(429 GENERATION_LIMIT_EXCEEDED)으로 막으면 남은 횟수를 다시 받는다.
 * 다른 기기에서 다 쓴 경우에도 레시피 홈 카드가 소진 상태(스낵바)로 바뀌게 한다(#322)
 */
export function invalidateQuotaIfUsedUp(queryClient: QueryClient, error: unknown) {
  if (isApiError(error) && error.code === "GENERATION_LIMIT_EXCEEDED") {
    void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
  }
}

/** 저장(API 34)·저장 취소(API 35) 요청 키. 요청을 부른 화면이 사라진 뒤에도 끝났는지 찾으려고 붙인다(waitForRecipeSaveSettled) */
export const RECIPE_SAVE_MUTATION_KEY = ["recipes", "save-toggle"] as const;

/**
 * 이 레시피의 저장·저장 취소 요청(API 34·35)이 모두 끝난 뒤의 저장 여부. 진행 중인 요청이 없으면 바로 답한다.
 * 두 요청은 성공·실패 처리에서 상세 캐시(API 30)의 saved를 고친 다음에 끝난 상태가 되므로, 끝났을 때 그 캐시를 읽는다.
 * 요청을 부른 화면이 이미 사라졌어도 QueryClient에서 기다린다. 상세 캐시가 없으면 undefined.
 */
export function waitForRecipeSaveSettled(
  queryClient: QueryClient,
  recipeId: number,
): Promise<boolean | undefined> {
  const filters: MutationFilters = {
    mutationKey: RECIPE_SAVE_MUTATION_KEY,
    predicate: (mutation) =>
      (mutation.state.variables as SaveRecipeVariables | undefined)?.recipeId === recipeId,
  };
  const readSaved = () =>
    queryClient.getQueryData<RecipeDetailData>(recipeKeys.detail(recipeId))?.saved;
  if (queryClient.isMutating(filters) === 0) return Promise.resolve(readSaved());
  return new Promise((resolve) => {
    const unsubscribe = queryClient.getMutationCache().subscribe(() => {
      if (queryClient.isMutating(filters) > 0) return;
      unsubscribe();
      resolve(readSaved());
    });
  });
}
