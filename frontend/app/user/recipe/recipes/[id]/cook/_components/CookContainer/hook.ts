import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/errors";
import { ingredientKeys } from "@/api/ingredients";
import { mealPlanKeys } from "@/api/meal-plans";
import { type CookRequestBody, type CookRequestItemData, recipeKeys } from "@/api/recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { buildFridgeAfterCookHref, type CookCompletePayload } from "@/lib/cook-feedback";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { pushBack, replaceBack } from "@/lib/nav-transition";

import { RECIPE_HOME_PATH } from "../../../../../_lib/recipe";
import { type CookItem, type CookPreview, toCookPreview } from "../../_lib/cook";
import { cookRecipe, fetchCookPreview } from "./api";

/** 요리 후 차감 미리보기(API 31). id가 양의 정수가 아니면 요청하지 않는다 */
function useCookPreviewQuery(recipeId: number | null, options?: { enabled?: boolean }) {
  const validId = recipeId !== null && Number.isInteger(recipeId) && recipeId > 0;
  return useQuery({
    queryKey: recipeKeys.cookPreview(recipeId ?? 0),
    queryFn: () => fetchCookPreview(recipeId ?? 0),
    enabled: validId && (options?.enabled ?? true),
  });
}

/**
 * 선택 재료 차감·요리 완료(API 32 POST /user/recipes/{id}/cook).
 * E25 ingredient_used·E49 cook_completed는 SERVER 이벤트라 프론트에서 중복 발행하지 않는다.
 * 성공 시 냉장고 목록·요약·상세·미리보기·저장 목록(바로 가능)과 식단 칸 진입 시 식단표 캐시를 무효화한다.
 */
function useCookRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: cookRecipe,
    onSuccess: (data, variables) => {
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

export type CookContainerOptions = {
  /** 차감할 재료(API 31). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  preview?: CookPreview;
  /** 주소의 레시피 id. 양의 정수가 아니면 null(잘못된 주소). live일 때만 쓴다 */
  recipeId?: number | null;
  /** 오늘 식단 칸에서 열었으면 그 칸 id(API 32 mealPlanSlotId로 넘긴다) */
  mealPlanSlotId?: number | null;
  /** 처음 체크해 둘 재료 ID. 없으면 모두 체크. 미리보기용(일부만 체크한 상태) */
  initialCheckedIds?: number[];
  /** 뺄 양 시트를 처음부터 열 재료 ID. 미리보기용(피그마 사용 재료 수량 수정) */
  initialEditingId?: number;
  /** 요리 완료(API 32) 성공 후 냉장고 이동·추천 바텀시트(#325)를 제어할 콜백. 없으면 냉장고 경로로 이동한다 */
  onCookSuccess?: (result: CookCompletePayload) => void;
  /** true면 미리보기(API 31)·요리 완료(API 32)를 실제로 부른다. 미리보기(app/dev)는 false라 요청을 보내지 않는다 */
  live?: boolean;
};

/** p4.1.1.2 재료 차감: 미리보기(API 31)·체크·뺄 양·요리 완료(API 32)와 이벤트(E48·E03) */
export function useCookContainer({
  preview,
  recipeId = null,
  mealPlanSlotId = null,
  initialCheckedIds,
  initialEditingId,
  onCookSuccess,
  live = false,
}: CookContainerOptions) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const toast = useTimedToast<string>();
  const mountedRef = useRef(false);
  const lastTrackedViewRef = useRef<number | null>(null);
  const lastTrackedErrorRef = useRef<unknown>(null);
  const invalidatedNotFoundRef = useRef<number | null>(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const previewQuery = useCookPreviewQuery(recipeId, { enabled: live && !preview });
  const cookMutation = useCookRecipeMutation();

  const previewData = previewQuery.data;
  const effectivePreview = useMemo<CookPreview | undefined>(
    () => preview ?? (live && previewData ? toCookPreview(previewData) : undefined),
    [preview, live, previewData],
  );

  // 해제한 재료를 기억한다(나머지는 체크). 재료 목록(API 31)이 나중에 와도 처음에 모두 체크된 채로 보인다
  const [unchecked, setUnchecked] = useState<ReadonlySet<number>>(
    () =>
      new Set(
        initialCheckedIds && preview
          ? preview.items
              .map((item) => item.ingredientId)
              .filter((id) => !initialCheckedIds.includes(id))
          : [],
      ),
  );
  const checkedCount = effectivePreview
    ? effectivePreview.items.filter((item) => !unchecked.has(item.ingredientId)).length
    : 0;
  // 사용자가 시트에서 고친 뺄 양(재료 ID → 냉장고 단위 양). 없으면 서버가 정한 양(API 31 amount, 단위 불일치 시 null)
  const [editedAmounts, setEditedAmounts] = useState<ReadonlyMap<number, number>>(new Map());
  const amountOf = (item: CookItem): number | null => {
    const edited = editedAmounts.get(item.ingredientId);
    if (edited !== undefined) return Math.min(edited, item.remainingAmount);
    return item.amount;
  };
  const [editingId, setEditingId] = useState<number | null>(initialEditingId ?? null);
  const editingItem =
    effectivePreview?.items.find((item) => item.ingredientId === editingId) ?? null;

  // E48 cook_deduct_viewed: 실제 미리보기 목록이 열렸을 때 레시피당 1회 기록
  useEffect(() => {
    if (!live || !effectivePreview || recipeId === null) return;
    if (lastTrackedViewRef.current === recipeId) return;
    lastTrackedViewRef.current = recipeId;
    track("cook_deduct_viewed", {
      recipe_id: recipeId,
      deduct_item_count: effectivePreview.items.length,
    });
  }, [live, effectivePreview, recipeId]);

  // E03 error_shown: 잘못된 주소·미리보기 조회 실패 오류 화면을 보였을 때 1회 기록
  useEffect(() => {
    if (!live || preview) return;
    const shownError =
      recipeId === null ? "RECIPE_NOT_FOUND" : previewQuery.isError ? previewQuery.error : null;
    if (!shownError || lastTrackedErrorRef.current === shownError) return;
    lastTrackedErrorRef.current = shownError;
    trackErrorShown(shownError);
  }, [live, preview, recipeId, previewQuery.isError, previewQuery.error]);

  // RECIPE_NOT_FOUND(404)로 열리지 않으면 목록으로 돌아갈 때 최신 목록을 받도록 캐시를 무효화한다
  useEffect(() => {
    if (!live || !previewQuery.isError || recipeId === null) return;
    if (!isApiError(previewQuery.error) || previewQuery.error.code !== "RECIPE_NOT_FOUND") return;
    if (invalidatedNotFoundRef.current === recipeId) return;
    invalidatedNotFoundRef.current = recipeId;
    void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
  }, [live, previewQuery.isError, previewQuery.error, recipeId, queryClient]);

  const handleAmountConfirm = (amount: number) => {
    if (editingId === null) return;
    const id = editingId;
    setEditedAmounts((prev) => new Map(prev).set(id, amount));
    setUnchecked((prev) => {
      const next = new Set(prev);
      next.delete(id);
      return next;
    });
    setEditingId(null);
  };

  const toggle = (id: number) =>
    setUnchecked((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const handleDeduct = () => {
    if (!effectivePreview) return;
    // 체크했는데 양을 모르는 재료(단위 종류가 달라 서버가 못 정함)가 있으면 먼저 그 재료의 뺄 양 시트를 연다
    const unknown = effectivePreview.items.find(
      (item) => !unchecked.has(item.ingredientId) && amountOf(item) === null,
    );
    if (unknown) {
      setEditingId(unknown.ingredientId);
      return;
    }
    if (!live || recipeId === null || cookMutation.isPending) return;

    // 선택한 항목만 전달한다. 모두 해제(0개)면 items: []로 차감 없는 요리 완료를 보낸다
    const items: CookRequestItemData[] = [];
    for (const item of effectivePreview.items) {
      if (unchecked.has(item.ingredientId)) continue;
      const amount = amountOf(item);
      if (amount === null) continue;
      items.push({ ingredientId: item.ingredientId, amount });
    }
    const body: CookRequestBody = mealPlanSlotId !== null ? { items, mealPlanSlotId } : { items };

    // E25 ingredient_used·E49 cook_completed는 SERVER 이벤트라 프론트에서 중복 발행하지 않는다
    cookMutation.mutate(
      { recipeId, body },
      {
        onSuccess: (data) => {
          if (!mountedRef.current) return;
          const payload: CookCompletePayload = {
            recipeId,
            deductedCount: data.deductedCount,
            mealPlanSlotId,
          };
          if (onCookSuccess) {
            onCookSuccess(payload);
            return;
          }
          replaceBack(router, buildFridgeAfterCookHref(recipeId));
        },
        onError: (error) => {
          if (!mountedRef.current) return;
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
          if (isApiError(error) && error.code === "RECIPE_NOT_FOUND") {
            replaceBack(router, RECIPE_HOME_PATH);
          }
        },
      },
    );
  };

  const isInvalidId = recipeId === null;
  const isNotFoundError =
    previewQuery.isError &&
    isApiError(previewQuery.error) &&
    previewQuery.error.code === "RECIPE_NOT_FOUND";
  /** 잘못된 주소·불러오기 실패. 없는 레시피면 다시 시도를 주지 않는다 */
  const loadError =
    live && !preview && (isInvalidId || previewQuery.isError)
      ? {
          message: isInvalidId
            ? getErrorMessageByCode("RECIPE_NOT_FOUND")
            : getErrorMessage(previewQuery.error),
          retry: !isInvalidId && !isNotFoundError ? () => void previewQuery.refetch() : null,
        }
      : null;

  return {
    loadError,
    goRecipeHome: () => pushBack(router, RECIPE_HOME_PATH),
    preview: effectivePreview,
    isChecked: (id: number) => !unchecked.has(id),
    isAmountEdited: (id: number) => editedAmounts.has(id),
    checkedCount,
    amountOf,
    toggle,
    editingItem,
    openAmountSheet: (id: number) => setEditingId(id),
    closeAmountSheet: () => setEditingId(null),
    handleAmountConfirm,
    handleDeduct,
    isPending: cookMutation.isPending,
    toast,
  };
}
