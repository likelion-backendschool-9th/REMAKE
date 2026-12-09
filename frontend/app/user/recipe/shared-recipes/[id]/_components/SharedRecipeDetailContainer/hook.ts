import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { type QueryClient, useMutation, useQueryClient } from "@tanstack/react-query";

import { CART_REMOVED_TOAST, cartKeys } from "@/api/cart";
import { recipeKeys } from "@/api/recipes";
import type { SharedRecipeAccess } from "@/api/shared-recipe-access";
import {
  cacheSharedRecipeDenial,
  removeUnavailableSharedRecipe,
  type SharedRecipeData,
  sharedRecipeKeys,
  type SharedReportReason,
} from "@/api/shared-recipes";
import { useSharedRecipeQuery } from "@/hooks/shared-recipes";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { type ClientEventProperties, track, trackErrorShown } from "@/lib/events";
import { replaceBack, replaceTab } from "@/lib/nav-transition";

import { SHARED_RECIPES_PATH, sharedRecipeEditPath } from "../../../../_lib/recipe";
import { getSharedErrorMessage } from "../../../_lib/shared-feedback";
import {
  type OwnerMenuAction,
  type ReportReason,
  type SharedRecipeDetail,
  toSharedRecipeDetail,
} from "../../_lib/shared-recipe-detail";
import { deleteSharedRecipe, reportSharedRecipe, setSharedRecipeSaved } from "./api";

type SharedSaveState = Pick<SharedRecipeData, "saved" | "saveCount">;

/**
 * 보이는 공유 글 상세 캐시의 저장 상태·저장 수만 바꾸고, 바꾸기 전 값을 돌려준다(낙관적 업데이트 되돌리기용).
 * 상세가 없거나 숨김·삭제 상태면 아무것도 바꾸지 않는다.
 */
function patchSharedRecipeSave(
  queryClient: QueryClient,
  id: number,
  next: (recipe: SharedSaveState) => SharedSaveState,
): SharedSaveState | undefined {
  const key = sharedRecipeKeys.detail(id);
  const prev = queryClient.getQueryData<SharedRecipeAccess<SharedRecipeData>>(key);
  if (prev?.state !== "visible") return undefined;
  const patched: SharedRecipeAccess<SharedRecipeData> = {
    state: "visible",
    recipe: { ...prev.recipe, ...next(prev.recipe) },
  };
  queryClient.setQueryData(key, patched);
  return { saved: prev.recipe.saved, saveCount: prev.recipe.saveCount };
}

/**
 * 하트·하단 버튼은 같은 저장 상태를 변경한다. 저장하면 부족한 재료가 장바구니에 담기고,
 * 저장을 취소하면 서버가 그 레시피로 담긴 내 장바구니 행을 지운다(#558). 둘 다 장바구니 목록을 다시 받는다(#559).
 * 누르자마자 하트와 저장 수를 바꾸고(낙관적 업데이트), 실패하면 누르기 전 값으로 되돌린 뒤 접근 거절을 반영한다.
 */
function useSharedRecipeSaveMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    mutationFn: (saved: boolean) => setSharedRecipeSaved(id, saved),
    onMutate: async (saved) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id) });
      const previous = patchSharedRecipeSave(queryClient, id, (recipe) =>
        recipe.saved === saved
          ? recipe
          : { saved, saveCount: Math.max(0, recipe.saveCount + (saved ? 1 : -1)) },
      );
      return { previous };
    },
    onError: (error, _saved, context) => {
      const previous = context?.previous;
      if (previous) patchSharedRecipeSave(queryClient, id, () => previous);
      return cacheSharedRecipeDenial(queryClient, id, error);
    },
    onSuccess: async (result) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id) });
      queryClient.setQueryData<SharedRecipeAccess<SharedRecipeData>>(
        sharedRecipeKeys.detail(id),
        (prev) =>
          prev?.state === "visible"
            ? {
                ...prev,
                recipe: { ...prev.recipe, saved: result.saved, saveCount: result.saveCount },
              }
            : prev,
      );
      void queryClient.invalidateQueries({ queryKey: recipeKeys.all });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.all });
      if (!result.saved || result.cartAddedCount > 0)
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
    },
  });
}

/** 공유 레시피 신고. 실패가 접근 거절이면 상세·공개 목록에 반영한다 */
function useReportSharedRecipeMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    onError: (error) => {
      return cacheSharedRecipeDenial(queryClient, id, error);
    },
    mutationFn: (reason: SharedReportReason) => reportSharedRecipe(id, reason),
  });
}

/** 작성자 삭제(204). 공유 캐시 정리 후 원본 shareable을 다시 조회해 같은 주 재공유를 허용한다(#564). */
function useDeleteSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: deleteSharedRecipe,
    onError: (error, id) => cacheSharedRecipeDenial(queryClient, id, error),
    onSuccess: async (_data, id) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      queryClient.removeQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      removeUnavailableSharedRecipe(queryClient, id);
      await queryClient.invalidateQueries({ queryKey: recipeKeys.all });
    },
  });
}

export type SharedRecipeDetailContainerOptions = {
  /** 공유 레시피 상세(API 52). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: SharedRecipeDetail;
  sharedRecipeId?: number | null;
  live?: boolean;
  viewContext?: Omit<ClientEventProperties["shared_recipe_viewed"], "shared_recipe_id"> | null;
  /** 신고 시트를 처음부터 연다. 미리보기용 */
  initialReportOpen?: boolean;
  /** 부족한 재료 토스트를 처음부터 띄운다(장바구니에 담은 개수). 미리보기용 */
  initialCartAddedCount?: number;
  /**
   * 작성자 메뉴(p4.1.4.2). 미리보기용. 실제 라우트는 API 52 `canDelete`를 쓴다.
   * 작성자면 신고 대신 "내 공유 레시피" 시트이고, 아래 저장 버튼은 없다.
   */
  canDelete?: boolean;
  /** 미리보기 수정 권한. 실제 라우트는 canEdit를 사용한다. */
  canEdit?: boolean;
  /** 작성자 메뉴를 처음부터 연다. 미리보기용(p4.1.4.2-삭제) */
  initialOwnerMenuOpen?: boolean;
  /** 미리보기에서 "수정" 다음으로 갈 주소. 실제 라우트는 그 글의 수정 화면으로 간다 */
  editHref?: string;
  /** 삭제 확인 뒤 호출. 미리보기용. 실제 라우트는 DELETE API를 쓴다. */
  onDelete?: () => void;
};

/** p4.1.4.1 공유 레시피 상세: 상세 조회·저장(하트 버스트)·신고·작성자 수정/삭제와 이벤트(E53·E03) */
export function useSharedRecipeDetailContainer({
  recipe: previewRecipe,
  sharedRecipeId = null,
  live = false,
  viewContext = null,
  initialReportOpen = false,
  initialCartAddedCount,
  canDelete: previewCanDelete = false,
  canEdit: previewCanEdit = previewCanDelete,
  initialOwnerMenuOpen = false,
  editHref,
  onDelete,
}: SharedRecipeDetailContainerOptions) {
  const router = useRouter();
  const query = useSharedRecipeQuery(sharedRecipeId, { enabled: live });
  const error = live && (sharedRecipeId === null || query.isError);
  const recipe = live
    ? !error && query.data
      ? toSharedRecipeDetail(query.data)
      : undefined
    : previewRecipe;
  const saveMutation = useSharedRecipeSaveMutation(sharedRecipeId ?? 0);
  const reportMutation = useReportSharedRecipeMutation(sharedRecipeId ?? 0);
  const deleteMutation = useDeleteSharedRecipeMutation();
  const busy = saveMutation.isPending || reportMutation.isPending || deleteMutation.isPending;
  const requestLock = useRef(false);
  const [isReportOpen, setIsReportOpen] = useState(initialReportOpen);
  const [isOwnerMenuOpen, setIsOwnerMenuOpen] = useState(initialOwnerMenuOpen);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  const canDelete = live ? Boolean(recipe && query.data?.canDelete === true) : previewCanDelete;
  const canEdit = live ? Boolean(recipe && query.data?.canEdit === true) : previewCanEdit;
  useScreen("shared_report", live && isReportOpen);
  const [savedOverride, setSavedOverride] = useState<boolean | null>(null);
  /** 하트 버스트. 저장할 때마다 숫자를 바꿔 처음부터 다시 그린다. null이면 없음 */
  const [burstKey, setBurstKey] = useState<number | null>(null);
  const playBurst = () => setBurstKey((key) => (key ?? 0) + 1);
  const toast = useTimedToast<{ variant: "success" | "error"; message: string }>(
    initialCartAddedCount
      ? {
          variant: "success",
          message: `부족한 재료 ${initialCartAddedCount}개를 장바구니에 담았어요`,
        }
      : null,
  );
  const saved = live ? (recipe?.saved ?? false) : (savedOverride ?? recipe?.saved ?? false);
  const saveCount = recipe
    ? live
      ? recipe.saveCount
      : recipe.saveCount + (saved === recipe.saved ? 0 : saved ? 1 : -1)
    : 0;
  const viewed = useRef(false);
  useEffect(() => {
    if (!live || !query.data || !viewContext || viewed.current) return;
    viewed.current = true;
    track("shared_recipe_viewed", { shared_recipe_id: query.data.id, ...viewContext });
  }, [live, query.data, viewContext]);
  useEffect(() => {
    if (live && query.error) trackErrorShown(query.error);
  }, [live, query.error]);

  const showError = (failure: unknown) => {
    trackErrorShown(failure);
    toast.show({ variant: "error", message: getSharedErrorMessage(failure) });
  };
  const toggleSave = async () => {
    if (!recipe || busy || requestLock.current) return;
    if (!live) {
      setSavedOverride(!saved);
      if (saved) {
        toast.dismiss();
        setBurstKey(null);
      } else playBurst();
      return;
    }
    requestLock.current = true;
    try {
      const result = await saveMutation.mutateAsync(!saved);
      if (saved) {
        setBurstKey(null);
        track("recipe_unsaved", { save_source: "shared" });
        if (result.cartRemovedCount > 0)
          toast.show({ variant: "success", message: CART_REMOVED_TOAST });
        else toast.dismiss();
      } else {
        // 실패한 저장을 축하하지 않도록 서버가 저장을 마친 뒤 띄운다
        playBurst();
        if (result.cartAddedCount > 0) {
          toast.show({
            variant: "success",
            message: `부족한 재료 ${result.cartAddedCount}개를 장바구니에 담았어요`,
          });
        }
      }
    } catch (failure) {
      showError(failure);
    } finally {
      requestLock.current = false;
    }
  };

  const handleOwnerConfirm = ([action]: OwnerMenuAction[]) => {
    if (!action || busy || !recipe) return;
    if ((action === "edit" && !canEdit) || (action === "delete" && !canDelete)) return;
    setIsOwnerMenuOpen(false);
    if (action === "delete") {
      setIsDeleteOpen(true);
      return;
    }
    const nextHref =
      live && sharedRecipeId !== null ? sharedRecipeEditPath(sharedRecipeId) : editHref;
    // 상세와 수정은 같은 방문 기록을 쓴다. 저장 후 상세로 돌아와도 이전 상세가 쌓이지 않는다.
    if (nextHref) replaceTab(router, nextHref);
  };

  const handleDeleteConfirm = async () => {
    if (!canDelete || !recipe || busy) return;
    if (live) {
      if (sharedRecipeId === null || requestLock.current) return;
      requestLock.current = true;
      setIsDeleteOpen(false);
      try {
        await deleteMutation.mutateAsync(sharedRecipeId);
        replaceBack(router, SHARED_RECIPES_PATH);
      } catch (failure) {
        showError(failure);
      } finally {
        requestLock.current = false;
      }
      return;
    }
    setIsDeleteOpen(false);
    onDelete?.();
  };

  const handleReport = async ([reason]: ReportReason[]) => {
    if (!reason || busy || requestLock.current) return;
    if (!live) {
      setIsReportOpen(false);
      return;
    }
    requestLock.current = true;
    try {
      await reportMutation.mutateAsync(reason);
      setIsReportOpen(false);
      toast.show({ variant: "success", message: "신고가 접수됐어요" });
    } catch (failure) {
      showError(failure);
    } finally {
      requestLock.current = false;
    }
  };

  return {
    recipe,
    /** 잘못된 주소·불러오기 실패·숨김. 이때는 오류 문구와 다시 시도(숨김이면 목록으로)만 보인다 */
    loadError: error
      ? {
          message:
            sharedRecipeId === null
              ? getErrorMessageByCode("SHARED_RECIPE_NOT_FOUND")
              : getSharedErrorMessage(query.error),
          retry: sharedRecipeId !== null && !query.isHidden ? () => void query.refetch() : null,
          isRetrying: query.isFetching,
          backToList: query.isHidden ? () => replaceBack(router, SHARED_RECIPES_PATH) : null,
        }
      : null,
    canDelete,
    canEdit,
    busy,
    saved,
    saveCount,
    toggleSave,
    /** 헤더 버튼: 작성자면 "내 공유 레시피" 시트, 아니면 신고 시트 */
    openMenu: () => {
      if (canDelete) setIsOwnerMenuOpen(true);
      else setIsReportOpen(true);
    },
    isOwnerMenuOpen,
    closeOwnerMenu: () => setIsOwnerMenuOpen(false),
    handleOwnerConfirm,
    isReportOpen,
    closeReport: () => setIsReportOpen(false),
    handleReport,
    isDeleteOpen,
    closeDelete: () => setIsDeleteOpen(false),
    handleDeleteConfirm,
    isDeleting: deleteMutation.isPending,
    burstKey,
    clearBurst: () => setBurstKey(null),
    toast,
  };
}
