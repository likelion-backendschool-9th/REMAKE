import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { CART_REMOVED_TOAST } from "@/api/cart";
import { isApiError } from "@/api/errors";
import { getRecipeMode, invalidateQuotaIfUsedUp, recipeKeys, setRecipeMode } from "@/api/recipes";
import { usageQuotaKeys } from "@/api/usage-quotas";
import { SNACKBAR_VISIBLE_MS } from "@/components/Snackbar/Snackbar";
import { useProfileQuery } from "@/hooks/profile";
import {
  useRecipeDetailQuery,
  useSaveRecipeMutation,
  useUnsaveRecipeMutation,
} from "@/hooks/recipes";
import { useUsageQuotasQuery } from "@/hooks/usage-quotas";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { pushBack, pushForward } from "@/lib/nav-transition";

import {
  clearRecipeQuotaNotice,
  markRecipeQuotaNotice,
  peekRecipeQuotaNotice,
  recipeQuotaLeftMessage,
  recipeResultPath,
} from "../../../../../_lib/recipe-generation";
import { SPEECH_ERROR_MESSAGE, useStepReader } from "../../../../_hooks/useStepReader";
import { RECIPE_HOME_PATH, recipePath } from "../../../../_lib/recipe";
import { useUnsavedLeaveNotice } from "../../_hooks/useUnsavedLeaveNotice";
import { type RecipeResult, toRecipeResult } from "../../_lib/recipe-result";
import { regenerateRecipe } from "./api";

export type ResultToast = { variant: "default" | "success" | "error"; message: string };
export type UnsavedAction = "cook" | "regenerate";

/** 같은 조건으로 다시 받기(API 29). 성공하면 새 상세 캐시를 채우고 처음 생성 모드를 이어 기억한다 */
function useRegenerateRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: regenerateRecipe,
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

export type RecipeResultContainerOptions = {
  /** 생성 결과(API 28·29 응답, 상세와 같은 모양). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: RecipeResult;
  /** 오늘 남은 레시피 생성 횟수(API 27 recipe.remaining). "레시피 다시 받기 N회" */
  remainingCount?: number;
  /** 주소의 레시피 id. 양의 정수가 아니면 null(잘못된 주소). live일 때만 쓴다 */
  recipeId?: number | null;
  /**
   * 생성·다시 받기 직후처럼 남은 횟수 알림을 처음부터 띄운다. 미리보기용.
   * remainingCount가 1 이상이면 "레시피 생성 N회 남았습니다" 토스트, 0이면 횟수 소진 스낵바
   */
  initialQuotaNotice?: boolean;
  /** 미저장 상태로 요리 완료·다시 받기를 눌렀을 때의 저장 확인 모달을 처음부터 연다. 미리보기용 */
  initialUnsavedModal?: UnsavedAction | null;
  /** true면 상세(API 30)·남은 횟수(API 27)·다시 받기(API 29)·저장/취소(API 34·35)를 실제로 부른다. 미리보기(app/dev)는 false라 요청을 보내지 않는다 */
  live?: boolean;
};

/**
 * p4.1.3 레시피 생성 결과: 상세·남은 횟수 알림, 저장 북마크, 단계 읽기, 요리 완료·다시 받기와
 * 저장하지 않았을 때의 저장 확인 모달
 */
export function useRecipeResultContainer({
  recipe,
  remainingCount,
  recipeId = null,
  initialQuotaNotice = false,
  initialUnsavedModal = null,
  live = false,
}: RecipeResultContainerOptions) {
  const router = useRouter();
  const previewNotice = !live && initialQuotaNotice ? remainingCount : undefined;
  const toast = useTimedToast<ResultToast>(
    previewNotice ? { variant: "default", message: recipeQuotaLeftMessage(previewNotice) } : null,
  );
  const quotaSnackbar = useTimedToast<true>(previewNotice === 0 || null, SNACKBAR_VISIBLE_MS);
  const mountedRef = useRef(false);
  /** 같은 렌더 틱 중복 클릭 방지용 활성 요청 플래그 */
  const activeRef = useRef(false);
  /** 다시 받기 요청 번호. 이탈·재시도로 번호가 바뀐 옛 요청의 응답은 무시한다 */
  const attemptRef = useRef(0);
  /** 진행 중인 AI 다시 받기 요청 취소용 컨트롤러 */
  const abortControllerRef = useRef<AbortController | null>(null);
  const lastTrackedErrorRef = useRef<unknown>(null);
  const [regenerateError, setRegenerateError] = useState<unknown>(null);
  /** 현재 화면에서 기다리고 있는 다시 받기 요청이 있는지(이탈하면 바로 false로 풀어 즉시 재시도 가능) */
  const [isRegenerating, setIsRegenerating] = useState(false);
  /** 미리보기(live=false)에서만 쓰는 로컬 북마크 토글 상태 */
  const [previewSavedOverride, setPreviewSavedOverride] = useState<boolean | null>(null);
  /** 저장하지 않은 상태로 요리 완료·다시 받기를 눌렀을 때 확인 모달이 기다리는 동작 */
  const [unsavedAction, setUnsavedAction] = useState<UnsavedAction | null>(
    !live ? initialUnsavedModal : null,
  );

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      attemptRef.current += 1;
      abortControllerRef.current?.abort();
      abortControllerRef.current = null;
      activeRef.current = false;
    };
  }, []);

  // 생성 직후에는 캐시(setQueryData)를 바로 쓰고, 새로고침·직접 들어오면 API 30으로 불러온다
  const detailQuery = useRecipeDetailQuery(recipeId, { enabled: live && !recipe });
  const quotaQuery = useUsageQuotasQuery({ enabled: live && remainingCount === undefined });
  // 프리미엄이면 횟수 소진 화면에 구독 안내를 두지 않는다(API 5 plan)
  const { data: profile } = useProfileQuery({ enabled: live });
  const regenerateMutation = useRegenerateRecipeMutation();
  const saveMutation = useSaveRecipeMutation();
  const unsaveMutation = useUnsaveRecipeMutation();

  const detailData = detailQuery.data;
  const effectiveRecipe = useMemo<RecipeResult | undefined>(
    () => recipe ?? (live && detailData ? toRecipeResult(detailData) : undefined),
    [recipe, live, detailData],
  );
  const effectiveRemainingCount =
    remainingCount ?? (live ? quotaQuery.data?.recipe.remaining : undefined);
  const isPremium = profile?.plan === "PREMIUM";

  // 생성·다시 받기로 횟수를 쓰고 이 화면에 왔으면, 성공 뒤 다시 받은 남은 횟수(API 27)를 한 번 알린다(#322).
  // 1회 이상이면 "레시피 생성 N회 남았습니다" 토스트, 0회면 횟수 소진 스낵바. 성공 전에 받아 둔 옛 값으로는 알리지 않는다
  const quotaData = quotaQuery.data;
  const quotaUpdatedAt = quotaQuery.dataUpdatedAt;
  const isQuotaFetching = quotaQuery.isFetching;
  const { show: showToast, dismiss: dismissToast } = toast;
  const { show: showQuotaSnackbar } = quotaSnackbar;
  useEffect(() => {
    if (!live) return;
    const notice = peekRecipeQuotaNotice(recipeId);
    if (!notice || !quotaData || isQuotaFetching || quotaUpdatedAt < notice.at) return;
    clearRecipeQuotaNotice(notice.recipeId);
    const left = quotaData.recipe.remaining;
    if (left === 0) {
      dismissToast();
      showQuotaSnackbar(true);
    } else {
      showToast({ variant: "default", message: recipeQuotaLeftMessage(left) });
    }
  }, [
    live,
    recipeId,
    quotaData,
    quotaUpdatedAt,
    isQuotaFetching,
    showToast,
    dismissToast,
    showQuotaSnackbar,
  ]);

  const reader = useStepReader(effectiveRecipe?.steps, {
    recipeId: effectiveRecipe?.id,
    live,
    onError: (error) => {
      if (!mountedRef.current) return;
      trackErrorShown(error);
      toast.show({ variant: "error", message: SPEECH_ERROR_MESSAGE });
    },
  });
  const isSavePending = saveMutation.isPending || unsaveMutation.isPending;
  const saved = live
    ? (effectiveRecipe?.saved ?? false)
    : (previewSavedOverride ?? effectiveRecipe?.saved ?? false);
  // 저장하지 않은 채 떠나면 도착한 화면에 "미저장 레시피는 3일 후 사라져요 / 저장" 스낵바(요리 완료·다시 받기는 제외).
  // 저장·저장 취소 요청 중에 떠나면 요청이 끝난 뒤의 저장 여부로 판단한다
  useUnsavedLeaveNotice(live ? effectiveRecipe?.id : undefined, saved, isSavePending);
  const isQuotaExhausted = effectiveRemainingCount === 0;
  const regenerateLabel =
    effectiveRemainingCount === undefined
      ? "레시피 다시 받기"
      : `레시피 다시 받기 ${effectiveRemainingCount}회`;

  // E03 error_shown: 잘못된 주소·조회 실패 오류 화면을 보였을 때 1회 기록
  useEffect(() => {
    if (!live || recipe) return;
    const shownError =
      recipeId === null ? "RECIPE_NOT_FOUND" : detailQuery.isError ? detailQuery.error : null;
    if (!shownError || lastTrackedErrorRef.current === shownError) return;
    lastTrackedErrorRef.current = shownError;
    trackErrorShown(shownError);
  }, [live, recipe, recipeId, detailQuery.isError, detailQuery.error]);

  const handlePlay = () => {
    const started = reader.play();
    if (live && started && effectiveRecipe) {
      track("step_play_started", { recipe_id: effectiveRecipe.id });
    }
  };

  const handlePlayFrom = (stepNo: number) => {
    const started = reader.playFrom(stepNo);
    if (live && started && effectiveRecipe) {
      track("step_play_started", { recipe_id: effectiveRecipe.id });
    }
  };

  const handleToggleSave = () => {
    if (!effectiveRecipe) return;
    if (!live) {
      setPreviewSavedOverride(!saved);
      return;
    }
    if (isSavePending) return;

    if (!saved) {
      // E44 recipe_saved는 SERVER 이벤트라 프론트에서 중복 전송하지 않는다
      saveMutation.mutate(
        { recipeId: effectiveRecipe.id },
        {
          onSuccess: (data) => {
            if (!mountedRef.current) return;
            if (data.cartAddedCount > 0) {
              toast.show({
                variant: "success",
                message: `부족한 재료 ${data.cartAddedCount}개를 장바구니에 담았어요`,
              });
            }
          },
          onError: (error) => {
            if (!mountedRef.current) return;
            trackErrorShown(error);
            toast.show({ variant: "error", message: getErrorMessage(error) });
          },
        },
      );
      return;
    }

    unsaveMutation.mutate(
      { recipeId: effectiveRecipe.id },
      {
        onSuccess: (data) => {
          track("recipe_unsaved", { save_source: "own" });
          if (!mountedRef.current) return;
          // 저장할 때 담은 장바구니 재료를 서버가 지웠으면 알리고, 아니면 남은 "담았어요" 토스트를 내린다(#559)
          if (data.cartRemovedCount > 0)
            toast.show({ variant: "success", message: CART_REMOVED_TOAST });
          else toast.dismiss();
        },
        onError: (error) => {
          if (isApiError(error) && error.code === "SAVED_RECIPE_NOT_FOUND") {
            // 이미 저장이 취소된 상태(멱등)라 오류 토스트 없이 성공과 같이 기록한다
            track("recipe_unsaved", { save_source: "own" });
            return;
          }
          if (!mountedRef.current) return;
          trackErrorShown(error);
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  const startRegenerate = () => {
    if (!live || !effectiveRecipe || activeRef.current) return;
    // 남은 횟수가 0이면 API를 부르지 않고 횟수 소진 스낵바를 띄운다(레시피 홈 카드와 같음, domain-rules 4).
    // 다른 기기에서 횟수를 써서 아직 0으로 보이지 않을 때는 서버 429를 받아 소진 화면을 보인다
    if (isQuotaExhausted) {
      toast.dismiss();
      showQuotaSnackbar(true);
      return;
    }
    reader.stop();
    const targetId = effectiveRecipe.id;
    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;
    attemptRef.current += 1;
    const attempt = attemptRef.current;
    activeRef.current = true;
    setIsRegenerating(true);
    setRegenerateError(null);

    track("recipe_regenerated", {
      recipe_mode: getRecipeMode(targetId) ?? "quick",
    });
    regenerateMutation.mutate(
      { recipeId: targetId, signal: controller.signal },
      {
        onSuccess: (data) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsRegenerating(false);
          // 새 결과 화면에서 남은 횟수 토스트(0회면 스낵바)를 한 번 띄운다
          markRecipeQuotaNotice(data.id);
          pushForward(router, recipeResultPath(data.id));
        },
        onError: (error) => {
          // 실패한 생성은 횟수를 차감하지 않으므로 횟수 캐시는 건드리지 않는다
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsRegenerating(false);
          setRegenerateError(error);
          trackErrorShown(error);
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  /** 다시 받기 화면에서 빠져나와 기존 레시피로 돌아온다. 진행 중인 요청은 취소하고 바로 다시 시도할 수 있게 둔다 */
  const leaveRegenerate = () => {
    attemptRef.current += 1;
    abortControllerRef.current?.abort();
    abortControllerRef.current = null;
    activeRef.current = false;
    regenerateMutation.reset();
    setIsRegenerating(false);
    setRegenerateError(null);
  };

  const goToCook = () => {
    if (!effectiveRecipe) return;
    reader.stop();
    pushForward(router, `${recipePath(effectiveRecipe.id)}/cook`);
  };

  const isRegeneratingActive = live && isRegenerating;
  const hasRegenerateError = live && regenerateError !== null;

  const handleCookClick = () => {
    if (!effectiveRecipe) return;
    if (!saved) {
      setUnsavedAction("cook");
      return;
    }
    goToCook();
  };

  const handleRegenerateClick = () => {
    if (!effectiveRecipe || isRegeneratingActive) return;
    if (isQuotaExhausted) {
      toast.dismiss();
      showQuotaSnackbar(true);
      return;
    }
    if (!saved) {
      setUnsavedAction("regenerate");
      return;
    }
    startRegenerate();
  };

  const handleProceedWithoutSaving = () => {
    const action = unsavedAction;
    setUnsavedAction(null);
    if (action === "cook") goToCook();
    else if (action === "regenerate") startRegenerate();
  };

  const handleSaveAndProceed = () => {
    if (!effectiveRecipe || !unsavedAction) return;
    const action = unsavedAction;
    if (!live) {
      setPreviewSavedOverride(true);
      setUnsavedAction(null);
      if (action === "cook") goToCook();
      return;
    }
    if (isSavePending) return;
    const cookHref = `${recipePath(effectiveRecipe.id)}/cook`;
    saveMutation.mutate(
      { recipeId: effectiveRecipe.id },
      {
        onSuccess: (data) => {
          if (!mountedRef.current) return;
          setUnsavedAction(null);
          if (data.cartAddedCount > 0) {
            const message = `부족한 재료 ${data.cartAddedCount}개를 장바구니에 담았어요`;
            if (action === "cook") showFlashToast(message, "success", cookHref);
            else toast.show({ variant: "success", message });
          }
          if (action === "cook") goToCook();
          else startRegenerate();
        },
        onError: (error) => {
          if (!mountedRef.current) return;
          setUnsavedAction(null);
          trackErrorShown(error);
          toast.show({ variant: "error", message: getErrorMessage(error) });
        },
      },
    );
  };

  const isInvalidId = recipeId === null;
  const isNotFoundError =
    detailQuery.isError &&
    isApiError(detailQuery.error) &&
    detailQuery.error.code === "RECIPE_NOT_FOUND";
  /** 잘못된 주소·불러오기 실패. 없는 레시피면 다시 시도를 주지 않는다 */
  const loadError =
    live && !recipe && (isInvalidId || detailQuery.isError)
      ? {
          message: isInvalidId
            ? getErrorMessageByCode("RECIPE_NOT_FOUND")
            : getErrorMessage(detailQuery.error),
          retry: !isInvalidId && !isNotFoundError ? () => void detailQuery.refetch() : null,
        }
      : null;

  return {
    /** 다시 받는 중("loading")·실패("error") 화면. 아니면 null */
    regenerateStatus: hasRegenerateError
      ? ("error" as const)
      : isRegeneratingActive
        ? ("loading" as const)
        : null,
    regenerateError,
    startRegenerate,
    leaveRegenerate,
    isPremium,
    loadError,
    goRecipeHome: () => pushBack(router, RECIPE_HOME_PATH),
    recipe: effectiveRecipe,
    saved,
    isSavePending,
    handleToggleSave,
    playingStepNo: reader.playingStepNo,
    isPlaying: reader.playingStepNo !== null,
    handlePlay,
    handlePlayFrom,
    stopReading: reader.stop,
    handleCookClick,
    handleRegenerateClick,
    regenerateLabel,
    isRegeneratingActive,
    unsavedAction,
    closeUnsavedModal: () => {
      if (!isSavePending) setUnsavedAction(null);
    },
    handleProceedWithoutSaving,
    handleSaveAndProceed,
    toast,
    quotaSnackbar,
  };
}
