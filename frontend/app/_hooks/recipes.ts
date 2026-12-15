// 레시피 쿼리 훅 중 여러 화면이 같이 쓰는 것(API 28·30·33·34·35·36·37).
// 타입·쿼리 키·요청 함수는 app/_api/recipes.ts에 있다.

import {
  type InfiniteData,
  type QueryClient,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { cartKeys } from "@/api/cart";
import { isApiError } from "@/api/errors";
import {
  fetchRecipeDetail,
  fetchSavedRecipesPage,
  generateRecipe,
  type GenerateRecipeVariables,
  invalidateQuotaIfUsedUp,
  RECIPE_SAVE_MUTATION_KEY,
  type RecipeDetailData,
  recipeKeys,
  SAVED_RECIPES_PAGE_SIZE,
  type SavedRecipeFilterParam,
  type SavedRecipeSortParam,
  type SavedRecipesPageData,
  saveRecipe,
  setRecipeMode,
  toggleRecipeFavorite,
  unsaveRecipe,
} from "@/api/recipes";
import { setMySharedRecipeFavorite } from "@/api/shared-recipes";
import { usageQuotaKeys } from "@/api/usage-quotas";

/** 레시피 상세(API 30). id가 양의 정수가 아니면 요청하지 않는다 */
export function useRecipeDetailQuery(recipeId: number | null, options?: { enabled?: boolean }) {
  const validId = recipeId !== null && Number.isInteger(recipeId) && recipeId > 0;
  return useQuery({
    queryKey: recipeKeys.detail(recipeId ?? 0),
    queryFn: () => fetchRecipeDetail(recipeId ?? 0),
    enabled: validId && (options?.enabled ?? true),
  });
}

/** AI 레시피 생성(API 28). 성공하면 상세 캐시를 채우고 생성 모드를 기억한다 */
export function useGenerateRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (variables: GenerateRecipeVariables) => generateRecipe(variables),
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
    queryFn: ({ pageParam }) =>
      fetchSavedRecipesPage({ filter: params.filter, sort: params.sort, page: pageParam, size }),
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
    enabled: options?.enabled ?? true,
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
    mutationFn: saveRecipe,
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
    mutationFn: unsaveRecipe,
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
    mutationFn: toggleRecipeFavorite,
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
