// 냉장고 재료 서버 상태(API 11~18). 냉장고 화면, 재료 추가·수정 화면,
// 레시피 만들기(재료 고르기)가 같이 쓰므로 여기 둔다(blueprint §5).
// 목록·요약·상세의 status·dDay는 서버 값을 그대로 쓴다(표시는 lib/format.ts formatDDay).
// 재료가 바뀌는 요청이 성공하면 목록·요약(추가·수정은 상세도)을 무효화한다. 삭제는 상세를 건드리지 않는다. 실패하면 건드리지 않는다.

import {
  keepPreviousData,
  type QueryClient,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";

import { api, isApiError, unwrap } from "@/lib/api/client";
import type { components } from "@/lib/api/schema";
import type { ResolvedUnit } from "@/lib/ingredient-form";

import { STALE_TIME } from "./cache-policy";
import { expenseKeys } from "./expenses";
import { notificationKeys } from "./notifications";

export type FridgeIngredientItem = components["schemas"]["FridgeIngredientResponse"];
export type FridgeIngredientListData = components["schemas"]["FridgeIngredientListResponse"];
export type FridgeSummaryData = components["schemas"]["FridgeSummaryResponse"];
export type IngredientDetailData = components["schemas"]["IngredientResponse"];
export type CreateIngredientBody = components["schemas"]["IngredientCreateRequest"];
export type UpdateIngredientBody = components["schemas"]["IngredientUpdateRequest"];
export type ConsumeIngredientBody = components["schemas"]["IngredientConsumeRequest"];
export type ConsumeIngredientData = components["schemas"]["IngredientConsumeResponse"];

/** 목록 거르기(API 12). 모두 선택이고 없으면 전체 */
export type IngredientFilter = {
  status?: FridgeIngredientItem["status"];
  storage?: FridgeIngredientItem["storage"];
  categoryCode?: FridgeIngredientItem["categoryCode"];
};

export const ingredientKeys = {
  all: ["ingredients"] as const,
  categories: () => [...ingredientKeys.all, "categories"] as const,
  lists: () => [...ingredientKeys.all, "list"] as const,
  /** 거르기가 없으면 목록 전체 키(["ingredients", "list"])와 같다 */
  list: (filter?: IngredientFilter) =>
    filter && Object.values(filter).some(Boolean)
      ? ([...ingredientKeys.lists(), filter] as const)
      : ingredientKeys.lists(),
  summary: () => [...ingredientKeys.all, "summary"] as const,
  details: () => [...ingredientKeys.all, "detail"] as const,
  detail: (id: number) => [...ingredientKeys.details(), id] as const,
  /** 단위 조회(API 14) 캐시 전체 */
  units: () => [...ingredientKeys.all, "unit"] as const,
  unit: (name: string, categoryCode: IngredientUnitCategory) =>
    [...ingredientKeys.units(), name, categoryCode ?? null] as const,
};

/** 카테고리 기본 보관 기간은 서버의 기준 데이터를 캐시해 사용한다. */
export function fetchIngredientCategories(queryClient: QueryClient) {
  return queryClient.fetchQuery({
    queryKey: ingredientKeys.categories(),
    staleTime: STALE_TIME.static,
    queryFn: async () => unwrap(await api.GET("/api/v1/user/ingredient-categories")),
  });
}

type QueryOptions = { enabled?: boolean };

/** 냉장고 재료 목록(API 12). 소비기한이 빠른 순이며 페이징이 없다. 거르기를 바꿀 때 이전 목록을 잠시 그대로 보인다 */
export function useIngredientsQuery(options?: QueryOptions & { filter?: IngredientFilter }) {
  return useQuery({
    queryKey: ingredientKeys.list(options?.filter),
    queryFn: async (): Promise<FridgeIngredientListData> =>
      unwrap(await api.GET("/api/v1/user/ingredients", { params: { query: options?.filter } })),
    placeholderData: keepPreviousData,
    enabled: options?.enabled ?? true,
  });
}

/** 전체·소비기한 단계별 개수(API 11). 거르기와 상관없이 전체 기준이다 */
export function useIngredientSummaryQuery(options?: QueryOptions) {
  return useQuery({
    queryKey: ingredientKeys.summary(),
    queryFn: async (): Promise<FridgeSummaryData> =>
      unwrap(await api.GET("/api/v1/user/ingredients/summary")),
    enabled: options?.enabled ?? true,
  });
}

/**
 * 재료 하나(API 13). 재료 수정 화면이 쓴다.
 * 화면을 닫으면 캐시를 바로 버린다(gcTime 0): 입력 값은 처음 받은 값으로 만들어 두고 나중에 받은 값으로 바꾸지 않아서,
 * 예전 캐시를 먼저 보이면 사용·폐기·수정 뒤에도 옛 수량·가격이 입력 칸에 남는다
 */
export function useIngredientQuery(id: number, options?: QueryOptions) {
  return useQuery({
    queryKey: ingredientKeys.detail(id),
    queryFn: async (): Promise<IngredientDetailData> =>
      unwrap(await api.GET("/api/v1/user/ingredients/{id}", { params: { path: { id } } })),
    gcTime: 0,
    // 열려 있는 동안은 다시 받지 않는다: 위쪽 재료 줄만 새 값이 되고 입력 칸은 처음 값이라 어긋나고, 저장하면 다른 기기의 변경을 덮어쓴다
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    enabled: options?.enabled ?? true,
  });
}

type IngredientUnitCategory = FridgeIngredientItem["categoryCode"] | null | undefined;

type IngredientUnitData = components["schemas"]["IngredientUnitResponse"];

/** API 14 응답 전체를 이름·카테고리별로 캐시한다. 같은 이름·카테고리는 한동안 다시 묻지 않는다(사전은 거의 바뀌지 않음) */
function fetchIngredientUnit(
  queryClient: QueryClient,
  name: string,
  categoryCode: IngredientUnitCategory,
): Promise<IngredientUnitData> {
  return queryClient.fetchQuery({
    queryKey: ingredientKeys.unit(name, categoryCode),
    queryFn: async () =>
      unwrap(
        await api.GET("/api/v1/user/ingredient-units", {
          params: { query: { name, ...(categoryCode ? { categoryCode } : {}) } },
        }),
      ),
    staleTime: STALE_TIME.static,
  });
}

/**
 * 재료명(과 카테고리)에 맞는 단위와 출처(API 14). 단위는 서버가 정하고, 출처가 DEFAULT(사전에 없어 기본값 개)일 때만
 * 처음 넣는 화면이 수량 시트에서 다른 단위를 고르게 한다(#642).
 * 화면이 입력할 때마다 부르므로 캐시에서 먼저 찾는다.
 */
export function useIngredientUnitResolver() {
  const queryClient = useQueryClient();
  return (name: string, categoryCode: IngredientUnitCategory): Promise<ResolvedUnit> =>
    fetchIngredientUnit(queryClient, name, categoryCode).then(({ unit, unitSource }) => ({
      unit,
      unitSource,
    }));
}

/**
 * 재료명이 사전과 정확히 같을 때의 재료 이미지(API 14 imageUrl, 등록하면 저장될 그림). 단위와 같은 캐시를 쓴다.
 * 사전에 없거나 묻기에 실패하면 undefined라 화면이 카테고리 이미지를 쓴다(getIngredientImage)
 */
export function useIngredientImageResolver() {
  const queryClient = useQueryClient();
  return (name: string, categoryCode: IngredientUnitCategory): Promise<string | undefined> =>
    fetchIngredientUnit(queryClient, name, categoryCode).then(
      ({ imageUrl }) => imageUrl ?? undefined,
      () => undefined,
    );
}

/**
 * 단위를 캐시 없이 서버에 다시 묻는다(API 14). 저장이 단위 변경으로 거절됐을 때 쓴다(#607):
 * 거절은 화면을 연 뒤 재료 사전이 바뀌었다는 뜻이라, 이 이름뿐 아니라 단위 캐시 전체를 지운다.
 * 캐시에 남은 옛 단위를 다시 쓰면 같은 이유로 또 거절된다(다른 이름·카테고리로 바꿔도 마찬가지)
 */
export function useFreshIngredientUnitResolver() {
  const queryClient = useQueryClient();
  const resolveUnit = useIngredientUnitResolver();
  return (name: string, categoryCode: IngredientUnitCategory) => {
    queryClient.removeQueries({ queryKey: ingredientKeys.units() });
    return resolveUnit(name, categoryCode);
  };
}

/**
 * 재료 하나(API 13)를 캐시를 거치지 않고 받는다. 수정 화면이 단위 변경으로 거절됐을 때 지금 단위 규칙(unitFollowsName)과
 * 수량을 고칠 수 있는지(amountEditable)만 알려고 쓴다(#607 리뷰). 화면이 쓰는 상세 캐시는 바꾸지 않아,
 * 입력과 견주는 기준(처음 받은 값)이 바뀌어 다른 기기의 변경을 덮어쓰는 일이 없다
 */
export async function fetchIngredientDetail(id: number): Promise<IngredientDetailData> {
  return unwrap(await api.GET("/api/v1/user/ingredients/{id}", { params: { path: { id } } }));
}

/** 목록·요약을 다시 받게 한다. 단위 캐시(API 14)는 사전이 거의 바뀌지 않아 남겨 둔다 */
function invalidateLists(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() }),
    queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() }),
  ]);
}

/** 재료가 바뀐 뒤: 목록·요약에 더해 상세도 다시 받게 한다 */
function invalidateIngredients(queryClient: QueryClient) {
  return Promise.all([
    invalidateLists(queryClient),
    queryClient.invalidateQueries({ queryKey: ingredientKeys.details() }),
  ]);
}

/** 임박 재료를 넣거나 기한을 임박으로 바꾸면 서버가 임박 알림을 바로 만든다(#621). 알림 띠가 1분 기다리지 않게 요약을 다시 받는다 */
function invalidateNotificationSummary(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: notificationKeys.summary() });
}

/**
 * 재료 직접 추가(API 15). 단위 대신 화면이 보여 준 단위를 confirmedUnit으로 보내고, 서버가 정한 단위와 다르면
 * INVALID_INPUT(fieldErrors.confirmedUnit)으로 거절된다(#607). 저장된 단위는 응답의 unit을 쓴다
 */
export function useCreateIngredientMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: CreateIngredientBody): Promise<IngredientDetailData> =>
      unwrap(await api.POST("/api/v1/user/ingredients", { body })),
    // 가격을 넣어 직접 등록한 재료는 그날 소비로 잡히므로(API 25·26) 나의 소비도 다시 받게 한다
    onSuccess: () =>
      Promise.all([
        invalidateIngredients(queryClient),
        queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
        invalidateNotificationSummary(queryClient),
      ]),
  });
}

/**
 * 재료 수정(API 16). 바뀐 값만 보낸다. 사용·폐기 기록이 있는 재료의 수량 수정은 INVALID_INPUT으로 거절된다.
 * 화면 단위(confirmedUnit)가 수정 뒤 단위와 다르면 INVALID_INPUT(fieldErrors.confirmedUnit)으로 거절된다(#607)
 */
export function useUpdateIngredientMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: UpdateIngredientBody): Promise<IngredientDetailData> =>
      unwrap(await api.PATCH("/api/v1/user/ingredients/{id}", { params: { path: { id } }, body })),
    // 수정하면 서버가 같은 재료의 직접 등록 기록(manual_ingredient_expenses)도 고치므로 나의 소비도 다시 받게 한다
    onSuccess: () =>
      Promise.all([
        invalidateIngredients(queryClient),
        queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
        invalidateNotificationSummary(queryClient),
      ]),
  });
}

/** 재료 삭제(API 17). 사용·폐기 기록이 있어도 지울 수 있다 */
export function useDeleteIngredientMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (): Promise<void> => {
      unwrap(await api.DELETE("/api/v1/user/ingredients/{id}", { params: { path: { id } } }));
    },
    // 지운 재료의 상세는 건드리지 않는다. 수정 화면이 아직 보고 있어서 지우거나 다시 받으면 이동하기 전에 404 화면이 잠깐 보인다.
    // 목록·요약만 다시 받는다(상세는 오래 쓰지 않으면 캐시에서 저절로 사라진다)
    onSuccess: () => invalidateLists(queryClient),
  });
}

/**
 * 재료 사용·폐기(API 18). 남은 양에서 amount를 빼고, 0이 되면 서버가 재료를 지운다(deleted).
 * 어느 재료인지는 누를 때 정하므로 id를 변수로 받는다. 성공하면 목록·요약·상세와 나의 소비를 다시 받는다.
 * 양이 모자라거나(INSUFFICIENT_QUANTITY) 이미 없는(INGREDIENT_NOT_FOUND) 경우도 화면 값이 낡은 것이라 똑같이 다시 받는다.
 */
export function useConsumeIngredientMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({
      id,
      ...body
    }: ConsumeIngredientBody & { id: number }): Promise<ConsumeIngredientData> =>
      unwrap(
        await api.POST("/api/v1/user/ingredients/{id}/consume", {
          params: { path: { id } },
          body,
        }),
      ),
    // 상세도 다시 받게 한다: 수정 화면이 예전 수량을 보이면 사용 기록이 생겨 수량을 고칠 수 없는데도 고치려 하게 된다.
    // 폐기하면 나의 소비의 버린 식비(API 25)와 버린 식재료(API 72)가 바뀌므로 소비도 다시 받게 한다(사용은 구분하지 않고 같이)
    onSuccess: () =>
      Promise.all([
        invalidateIngredients(queryClient),
        queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
      ]),
    onError: (error) => {
      if (
        isApiError(error) &&
        (error.code === "INSUFFICIENT_QUANTITY" || error.code === "INGREDIENT_NOT_FOUND")
      ) {
        void invalidateIngredients(queryClient);
      }
    },
  });
}
