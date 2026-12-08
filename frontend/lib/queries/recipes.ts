// AI 레시피 생성·다시 받기·상세·요리 차감 미리보기·요리 완료·저장 목록·저장·저장 취소·즐겨찾기
// (API 28 POST /user/recipes/generate, 29 POST /user/recipes/{id}/regenerate, 30 GET /user/recipes/{id},
// 31 GET /user/recipes/{id}/cook-preview, 32 POST /user/recipes/{id}/cook,
// 33 GET /user/saved-recipes, 34 PUT /user/saved-recipes/{recipeId}, 35 DELETE /user/saved-recipes/{recipeId},
// 36 PUT /user/saved-recipes/{recipeId}/favorite, 37 DELETE /user/saved-recipes/{recipeId}/favorite).
// 생성은 동기 응답(서버 최대 60초)이라 TIMEOUT_MS.ai(120초) fetch를 쓴다.
// 하루 횟수는 성공할 때만 차감되므로, 남은 횟수 캐시는 onSuccess에서 무효화한다. 실패 중에는 횟수 소진(429)일 때만 다시 받는다.

import {
  type InfiniteData,
  type MutationFilters,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { api, createApiFetch, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import { isApiError } from "@/lib/api/errors";
import type { components } from "@/lib/api/schema";
import type { ClientEventProperties } from "@/lib/events";
import { markTestTaskAuto } from "@/lib/test-session";

import { cartKeys } from "./cart";
import { ingredientKeys } from "./ingredients";
import { mealPlanKeys } from "./meal-plans";
// shared-recipes.ts도 이 파일의 recipeKeys를 쓰지만, 둘 다 함수 안에서만 써서 서로 불러와도 문제없다
import { setMySharedRecipeFavorite } from "./shared-recipes";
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

// ===== 쿼리·뮤테이션 =====

export function useRecipeDetailQuery(recipeId: number | null, options?: { enabled?: boolean }) {
  const validId = recipeId !== null && Number.isInteger(recipeId) && recipeId > 0;
  return useQuery({
    queryKey: recipeKeys.detail(recipeId ?? 0),
    queryFn: async (): Promise<RecipeDetailData> =>
      unwrap(
        await api.GET("/api/v1/user/recipes/{id}", {
          params: { path: { id: recipeId ?? 0 } },
        }),
      ),
    enabled: validId && (options?.enabled ?? true),
  });
}

export function useGenerateRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: GenerateRecipeVariables): Promise<RecipeDetailData> =>
      unwrap(
        await api.POST("/api/v1/user/recipes/generate", {
          body: variables.body,
          fetch: aiFetch,
          signal: variables.signal,
        }),
      ),
    onSuccess: (data, variables) => {
      queryClient.setQueryData(recipeKeys.detail(data.id), data);
      setRecipeMode(data.id, variables.body.mode === "CUSTOM" ? "custom" : "quick");
      void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
      // 미저장 레시피도 만든 뒤 3일 동안 저장 목록(사용자 레시피)에 보이므로 목록 캐시를 무효화한다(#681)
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
    },
    onError: (error) => invalidateQuotaIfUsedUp(queryClient, error),
  });
}

/**
 * 서버가 횟수 소진(429 GENERATION_LIMIT_EXCEEDED)으로 막으면 남은 횟수를 다시 받는다.
 * 다른 기기에서 다 쓴 경우에도 레시피 홈 카드가 소진 상태(스낵바)로 바뀌게 한다(#322)
 */
function invalidateQuotaIfUsedUp(queryClient: QueryClient, error: unknown) {
  if (isApiError(error) && error.code === "GENERATION_LIMIT_EXCEEDED") {
    void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
  }
}

export function useRegenerateRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: RegenerateRecipeVariables): Promise<RecipeDetailData> =>
      unwrap(
        await api.POST("/api/v1/user/recipes/{id}/regenerate", {
          params: { path: { id: variables.recipeId } },
          fetch: aiFetch,
          signal: variables.signal,
        }),
      ),
    onSuccess: (data, variables) => {
      queryClient.setQueryData(recipeKeys.detail(data.id), data);
      const prevMode = getRecipeMode(variables.recipeId);
      if (prevMode) setRecipeMode(data.id, prevMode);
      void queryClient.invalidateQueries({ queryKey: usageQuotaKeys.all });
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
    },
    onError: (error) => invalidateQuotaIfUsedUp(queryClient, error),
  });
}

/**
 * 요리 후 차감 미리보기(API 31 GET /user/recipes/{id}/cook-preview).
 * 레시피 재료와 짝지어진 내 냉장고 재료·차감 예정량(냉장고 단위, 단위 종류 불일치 시 null)을 돌려준다.
 */
export function useCookPreviewQuery(recipeId: number | null, options?: { enabled?: boolean }) {
  const validId = recipeId !== null && Number.isInteger(recipeId) && recipeId > 0;
  return useQuery({
    queryKey: recipeKeys.cookPreview(recipeId ?? 0),
    queryFn: async (): Promise<CookPreviewData> =>
      unwrap(
        await api.GET("/api/v1/user/recipes/{id}/cook-preview", {
          params: { path: { id: recipeId ?? 0 } },
        }),
      ),
    enabled: validId && (options?.enabled ?? true),
  });
}

/**
 * 선택 재료 차감·요리 완료(API 32 POST /user/recipes/{id}/cook).
 * E25 ingredient_used·E49 cook_completed는 SERVER 이벤트라 프론트에서 중복 발행하지 않는다.
 * 성공 시 냉장고 목록·요약·상세·미리보기·저장 목록(바로 가능)과 식단 칸 진입 시 식단표 캐시를 무효화한다.
 */
export function useCookRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: CookRecipeVariables): Promise<CookResponseData> =>
      unwrap(
        await api.POST("/api/v1/user/recipes/{id}/cook", {
          params: { path: { id: variables.recipeId } },
          body: variables.body,
        }),
      ),
    onSuccess: (data, variables) => {
      // 사용성 테스트(#453·#480): 요리 후 재료를 1개 이상 차감하면 AI 레시피 과제를 자동 체크한다(12/2 결정).
      // 저장, 차감 없는 "요리 완료"(items: []), 식단표 칸에서 한 요리(mealPlanSlotId 있음)는 치지 않는다.
      // 테스트 중이 아니면 아무 일도 하지 않는다
      if (data.deductedCount > 0 && variables.body.mealPlanSlotId === undefined) {
        markTestTaskAuto("recipe");
      }
      void queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() });
      void queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() });
      void queryClient.invalidateQueries({ queryKey: ingredientKeys.details() });
      void queryClient.invalidateQueries({ queryKey: recipeKeys.cookPreview(variables.recipeId) });
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      if (variables.body.mealPlanSlotId !== undefined) {
        void queryClient.invalidateQueries({ queryKey: mealPlanKeys.all });
      }
    },
    onError: (error, variables) => {
      if (!isApiError(error)) return;
      if (error.code === "COOK_ITEM_INVALID" || error.code === "INSUFFICIENT_QUANTITY") {
        void queryClient.invalidateQueries({
          queryKey: recipeKeys.cookPreview(variables.recipeId),
        });
        void queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() });
        void queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() });
        void queryClient.invalidateQueries({ queryKey: ingredientKeys.details() });
      } else if (error.code === "RECIPE_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      }
    },
  });
}

/** 저장한 레시피 목록(API 33 GET /user/saved-recipes). 필터·정렬별로 페이지 단위 조회한다 */
export function useSavedRecipesInfiniteQuery(
  params: {
    filter: SavedRecipeFilterParam;
    sort: SavedRecipeSortParam;
    size?: number;
  },
  options?: { enabled?: boolean },
) {
  const size = params.size ?? SAVED_RECIPES_PAGE_SIZE;
  return useInfiniteQuery({
    queryKey: recipeKeys.savedList(params.filter, params.sort, size),
    initialPageParam: 0,
    queryFn: async ({ pageParam }): Promise<SavedRecipesPageData> =>
      unwrap(
        await api.GET("/api/v1/user/saved-recipes", {
          params: {
            query: {
              filter: params.filter,
              sort: params.sort,
              page: pageParam,
              size,
            },
          },
        }),
      ),
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
    enabled: options?.enabled ?? true,
  });
}

/** 저장(API 34)·저장 취소(API 35) 요청 키. 요청을 부른 화면이 사라진 뒤에도 끝났는지 찾으려고 붙인다(waitForRecipeSaveSettled) */
const RECIPE_SAVE_MUTATION_KEY = ["recipes", "save-toggle"] as const;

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

type RecipeSaveState = Pick<RecipeDetailData, "saved" | "favorite">;

/**
 * 상세 캐시의 저장·즐겨찾기 값만 바꾸고, 바꾸기 전 값을 돌려준다(낙관적 업데이트 되돌리기용).
 * 상세를 아직 받지 않았으면 아무것도 바꾸지 않고 undefined를 돌려준다.
 */
function patchRecipeSaveState(
  queryClient: QueryClient,
  recipeId: number,
  patch: Partial<RecipeSaveState>,
): RecipeSaveState | undefined {
  const key = recipeKeys.detail(recipeId);
  const prev = queryClient.getQueryData<RecipeDetailData>(key);
  if (!prev) return undefined;
  queryClient.setQueryData<RecipeDetailData>(key, { ...prev, ...patch });
  return { saved: prev.saved, favorite: prev.favorite };
}

/** 저장 목록(무한 스크롤 페이지 전체)에서 한 레시피의 즐겨찾기 값만 바꾼다(낙관적 업데이트와 되돌리기) */
function patchSavedListFavorite(queryClient: QueryClient, recipeId: number, favorite: boolean) {
  queryClient.setQueriesData<InfiniteData<SavedRecipesPageData>>(
    { queryKey: recipeKeys.savedAll() },
    (prev) =>
      prev
        ? {
            ...prev,
            pages: prev.pages.map((page) => ({
              ...page,
              content: page.content.map((item) =>
                item.recipeId === recipeId ? { ...item, favorite } : item,
              ),
            })),
          }
        : prev,
  );
}

/**
 * 내 레시피 저장(API 34 PUT /user/saved-recipes/{recipeId}).
 * E44 recipe_saved·E62 cart_item_added는 SERVER 이벤트라 프론트에서 중복 전송하지 않는다(X-Screen은 공통 fetch가 첨부).
 */
export function useSaveRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: [...RECIPE_SAVE_MUTATION_KEY, "save"],
    mutationFn: async (variables: SaveRecipeVariables): Promise<SaveRecipeResponseData> =>
      unwrap(
        await api.PUT("/api/v1/user/saved-recipes/{recipeId}", {
          params: { path: { recipeId: variables.recipeId } },
        }),
      ),
    // 누르자마자 북마크를 채운다(낙관적 업데이트). 실패하면 누르기 전 값으로 되돌린다
    onMutate: async (variables) => {
      await queryClient.cancelQueries({ queryKey: recipeKeys.detail(variables.recipeId) });
      return { previous: patchRecipeSaveState(queryClient, variables.recipeId, { saved: true }) };
    },
    onSuccess: (data, variables) => {
      patchRecipeSaveState(queryClient, variables.recipeId, { saved: data.saved });
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      if (data.cartAddedCount > 0) {
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      }
    },
    onError: (error, variables, context) => {
      if (context?.previous)
        patchRecipeSaveState(queryClient, variables.recipeId, context.previous);
      if (isApiError(error) && error.code === "RECIPE_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      }
    },
  });
}

/**
 * 내 저장 레시피 취소(API 35 DELETE /user/saved-recipes/{recipeId}).
 * 저장 목록에서 빼고, 서버가 그 레시피로 담긴 내 장바구니 행도 함께 지운다(#558). 원본 레시피·공유 글은 남는다.
 * 응답은 200 { saved: false, cartRemovedCount }(이전 204). 지운 장바구니 행 수와 상관없이 장바구니 목록을 다시 받는다(#559).
 */
export function useUnsaveRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: [...RECIPE_SAVE_MUTATION_KEY, "unsave"],
    mutationFn: async (variables: UnsaveRecipeVariables) =>
      unwrap(
        await api.DELETE("/api/v1/user/saved-recipes/{recipeId}", {
          params: { path: { recipeId: variables.recipeId } },
        }),
      ),
    // 누르자마자 상세의 저장·즐겨찾기를 끈다(낙관적 업데이트). 이미 취소된 상태(SAVED_RECIPE_NOT_FOUND)가 아닌 실패면 되돌린다.
    // 공유한 글 목록의 별은 저장 안 됨(null) 상태가 있어 성공한 뒤에만 맞춘다
    onMutate: async (variables) => {
      await queryClient.cancelQueries({ queryKey: recipeKeys.detail(variables.recipeId) });
      return {
        previous: patchRecipeSaveState(queryClient, variables.recipeId, {
          saved: false,
          favorite: false,
        }),
      };
    },
    onSuccess: (_data, variables) => {
      patchRecipeSaveState(queryClient, variables.recipeId, { saved: false, favorite: false });
      // 공유한 글 목록의 같은 원본 줄도 꺼진 별(저장 안 됨)로 되돌린다. 안 그러면 다시 받기 전까지 켜진 별이 남는다
      setMySharedRecipeFavorite(queryClient, variables.recipeId, null);
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      void queryClient.invalidateQueries({ queryKey: cartKeys.all });
    },
    onError: (error, variables, context) => {
      const alreadyUnsaved = isApiError(error) && error.code === "SAVED_RECIPE_NOT_FOUND";
      if (!alreadyUnsaved && context?.previous) {
        patchRecipeSaveState(queryClient, variables.recipeId, context.previous);
      }
      if (!isApiError(error)) return;
      if (alreadyUnsaved) {
        patchRecipeSaveState(queryClient, variables.recipeId, { saved: false, favorite: false });
        setMySharedRecipeFavorite(queryClient, variables.recipeId, null);
        void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      } else if (error.code === "RECIPE_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      }
    },
  });
}

/**
 * 저장 레시피 즐겨찾기 켜기·끄기(API 36 PUT / 37 DELETE /user/saved-recipes/{recipeId}/favorite).
 * 누르자마자 상세·저장 목록의 별만 바꾸고(낙관적 업데이트), 실패하면 그 레시피의 별만 누르기 전 값으로 되돌린다.
 * 성공한 서버 응답대로 상세·저장 목록 캐시를 갱신하고 목록을 재조회한다.
 */
export function useToggleFavoriteMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (variables: ToggleFavoriteVariables): Promise<FavoriteResponseData> => {
      const params = { path: { recipeId: variables.recipeId } };
      return unwrap(
        variables.favorite
          ? await api.PUT("/api/v1/user/saved-recipes/{recipeId}/favorite", { params })
          : await api.DELETE("/api/v1/user/saved-recipes/{recipeId}/favorite", { params }),
      );
    },
    // 별만 먼저 바꾼다. 자동 저장(saved·expiresAt)과 공유한 글 목록의 별은 서버 응답을 받은 뒤 onSuccess에서 맞춘다
    onMutate: async (variables) => {
      await Promise.all([
        queryClient.cancelQueries({ queryKey: recipeKeys.detail(variables.recipeId) }),
        queryClient.cancelQueries({ queryKey: recipeKeys.savedAll() }),
      ]);
      patchRecipeSaveState(queryClient, variables.recipeId, { favorite: variables.favorite });
      patchSavedListFavorite(queryClient, variables.recipeId, variables.favorite);
    },
    // 캐시는 요청마다 여기서 고친다. mutate에 넘긴 개별 콜백은 연달아 누르면 마지막 요청 것만 실행된다.
    // 미저장 내 레시피를 즐겨찾기하면 서버가 자동 저장(부족 재료 장바구니 담기 포함)하므로(#671)
    // saved·expiresAt도 함께 갱신하고, 이미 저장된 줄이 아니면 장바구니 캐시도 다시 받는다
    onSuccess: (data, variables) => {
      const prevDetail = queryClient.getQueryData<RecipeDetailData>(
        recipeKeys.detail(variables.recipeId),
      );
      const savedQueries = queryClient.getQueriesData<InfiniteData<SavedRecipesPageData>>({
        queryKey: recipeKeys.savedAll(),
      });
      const wasKnownSaved =
        prevDetail?.saved === true ||
        savedQueries.some(([, cached]) =>
          cached?.pages.some((page) =>
            page.content.some((item) => item.recipeId === variables.recipeId && item.saved),
          ),
        );

      queryClient.setQueryData<RecipeDetailData>(recipeKeys.detail(variables.recipeId), (prev) =>
        prev
          ? {
              ...prev,
              favorite: data.favorite,
              ...(data.favorite ? { saved: true } : {}),
            }
          : prev,
      );
      // 공유한 글 목록의 같은 원본 줄 별도 맞춘다
      setMySharedRecipeFavorite(queryClient, variables.recipeId, data.favorite);
      queryClient.setQueriesData<InfiniteData<SavedRecipesPageData>>(
        { queryKey: recipeKeys.savedAll() },
        (prev) =>
          prev
            ? {
                ...prev,
                pages: prev.pages.map((page) => ({
                  ...page,
                  content: page.content.map((item) =>
                    item.recipeId === variables.recipeId
                      ? {
                          ...item,
                          favorite: data.favorite,
                          ...(data.favorite ? { saved: true, expiresAt: null } : {}),
                        }
                      : item,
                  ),
                })),
              }
            : prev,
      );
      void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
      if (data.favorite && !wasKnownSaved) {
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      }
    },
    onError: (error, variables) => {
      // 누르기 전 값은 바꾼 값의 반대다(별 하나를 켜거나 끄는 요청)
      patchRecipeSaveState(queryClient, variables.recipeId, { favorite: !variables.favorite });
      patchSavedListFavorite(queryClient, variables.recipeId, !variables.favorite);
      if (
        isApiError(error) &&
        (error.code === "SAVED_RECIPE_NOT_FOUND" || error.code === "RECIPE_NOT_FOUND")
      ) {
        void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
        void queryClient.invalidateQueries({ queryKey: recipeKeys.detail(variables.recipeId) });
      }
    },
  });
}
