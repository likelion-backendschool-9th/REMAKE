"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import dynamic from "next/dynamic";
import { useRouter } from "next/navigation";

import { MenuDotsVerticalIcon } from "@solar-icons/react/bold";
import { useQueryClient } from "@tanstack/react-query";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { IconButton } from "@/components/IconButton/IconButton";
import { ResultState } from "@/components/ResultState/ResultState";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/errors";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { type ClientEventProperties, track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { reloadOnImportError } from "@/lib/lazy-import";
import { pushBack, pushForward, replaceBack } from "@/lib/nav-transition";
import { CART_REMOVED_TOAST } from "@/lib/queries/cart";
import { useProfileQuery } from "@/lib/queries/profile";
import { recipeKeys, useRecipeDetailQuery, useUnsaveRecipeMutation } from "@/lib/queries/recipes";
import { isRecipeShareCoachEligible } from "@/lib/recipe-share-coach-mark";

import { ReadingIndicator } from "../../../../_components/ReadingIndicator/ReadingIndicator";
import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import { SPEECH_ERROR_MESSAGE, useStepReader } from "../../../../_hooks/useStepReader";
import { RECIPE_HOME_PATH, recipePath, SHARED_RECIPES_PATH } from "../../../../_lib/recipe";
import { useRecipeShareCoach } from "../../_hooks/useRecipeShareCoach";
import { type RecipeDetail, toRecipeDetail } from "../../_lib/recipe-detail";

import styles from "./RecipeDetailContainer.module.css";

const RecipeShareCoachSheet = dynamic(
  reloadOnImportError(() =>
    import("../RecipeShareCoachSheet/RecipeShareCoachSheet").then(
      (mod) => mod.RecipeShareCoachSheet,
    ),
  ),
  { ssr: false },
);

type MenuAction = "DELETE" | "SHARE";
type RecipeDetailOrigin = ClientEventProperties["recipe_detail_viewed"]["detail_origin"];

type RecipeDetailContainerProps = {
  /** 레시피 상세(API 30). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: RecipeDetail;
  /** 주소의 레시피 id. 양의 정수가 아니면 null(잘못된 주소). live일 때만 쓴다 */
  recipeId?: number | null;
  /** 어디에서 열었는지(E43 recipe_detail_viewed). 기본값 saved */
  detailOrigin?: RecipeDetailOrigin;
  /** 식단 칸에서 열었으면 그 칸 id(요리 완료 화면으로 넘긴다) */
  mealPlanSlotId?: number | null;
  /** ⋮ 시트를 처음부터 연다. 미리보기용 */
  initialMenuOpen?: boolean;
  /** 공유 안내 미리보기. 실제 계정 이력을 쓰지 않는다. */
  initialShareCoachOpen?: boolean;
  /** ⋮ 시트에서 미리 골라 둘 항목. 미리보기용(피그마 케밥 클릭-액티브) */
  initialMenuAction?: MenuAction;
  /** 읽는 중인 단계로 그린다(소리는 내지 않음). 미리보기용 */
  initialPlayingStepNo?: number;
  /** true면 상세(API 30)·저장 취소(API 35)를 실제로 부른다. 미리보기(app/dev)는 false라 요청을 보내지 않는다 */
  live?: boolean;
};

/**
 * p4.1.1 레시피 상세. 서브 헤더(← 제목 ⋮), 재료 준비, 만드는 방법(재생하기), Tips!, 아래 "요리 완료"(→ 재료 차감 p4.1.1.2).
 * ⋮: "삭제하기"(내 저장 목록에서만 빠짐, API 35) / "공유하기"(→ 공유 작성 p4.1.1.1, 이번 주에 공유했으면 막음).
 * 상태: 기본 / 케밥 클릭-디세이블·액티브 / 레시피 재생 / 스켈레톤(실제 라우트 처음 상태) / 잘못된 주소·불러오기 실패.
 */
export function RecipeDetailContainer({
  recipe,
  recipeId = null,
  detailOrigin = "saved",
  mealPlanSlotId = null,
  initialMenuOpen = false,
  initialShareCoachOpen = false,
  initialMenuAction,
  initialPlayingStepNo,
  live = false,
}: RecipeDetailContainerProps) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const toast = useTimedToast<string>();
  const [isMenuOpen, setIsMenuOpen] = useState(initialMenuOpen);
  const menuRef = useRef<HTMLSpanElement>(null);
  const [previewCoachOpen, setPreviewCoachOpen] = useState(!live && initialShareCoachOpen);
  const [hasOpenedCoach, setHasOpenedCoach] = useState(initialShareCoachOpen);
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

  const { data: profile } = useProfileQuery({ enabled: live });
  const detailQuery = useRecipeDetailQuery(recipeId, { enabled: live && !recipe });
  const unsaveMutation = useUnsaveRecipeMutation();

  const detailData = detailQuery.data;
  const effectiveRecipe = useMemo<RecipeDetail | undefined>(
    () => recipe ?? (live && detailData ? toRecipeDetail(detailData) : undefined),
    [recipe, live, detailData],
  );

  const reader = useStepReader(effectiveRecipe?.steps, {
    recipeId: effectiveRecipe?.id,
    live,
    initialStepNo: initialPlayingStepNo,
    onError: (error) => {
      if (!mountedRef.current) return;
      trackErrorShown(error);
      toast.show(SPEECH_ERROR_MESSAGE);
    },
  });
  const isPlaying = reader.playingStepNo !== null;
  const coach = useRecipeShareCoach({
    viewer: profile,
    recipeId: effectiveRecipe?.id,
    ready:
      live &&
      isRecipeShareCoachEligible(profile) &&
      detailOrigin === "saved" &&
      mealPlanSlotId === null &&
      !!effectiveRecipe?.saved &&
      effectiveRecipe.shareable &&
      !detailQuery.isFetching &&
      !unsaveMutation.isPending &&
      !isMenuOpen &&
      !isPlaying,
  });
  const coaching = coach.isOpen || previewCoachOpen;
  if (coaching && !hasOpenedCoach) setHasOpenedCoach(true);
  const closeCoach = () => {
    coach.close();
    setPreviewCoachOpen(false);
    requestAnimationFrame(() => {
      const button = menuRef.current?.querySelector("button");
      if (button?.checkVisibility()) button.focus();
    });
  };

  // E43 recipe_detail_viewed: 실제 상세 데이터가 열렸을 때 레시피당 1회 기록
  useEffect(() => {
    if (!live || !effectiveRecipe) return;
    if (lastTrackedViewRef.current === effectiveRecipe.id) return;
    lastTrackedViewRef.current = effectiveRecipe.id;
    track("recipe_detail_viewed", {
      recipe_id: effectiveRecipe.id,
      detail_origin: detailOrigin,
    });
  }, [live, effectiveRecipe, detailOrigin]);

  // E03 error_shown: 잘못된 주소·조회 실패 오류 화면을 보였을 때 1회 기록
  useEffect(() => {
    if (!live || recipe) return;
    const shownError =
      recipeId === null ? "RECIPE_NOT_FOUND" : detailQuery.isError ? detailQuery.error : null;
    if (!shownError || lastTrackedErrorRef.current === shownError) return;
    lastTrackedErrorRef.current = shownError;
    trackErrorShown(shownError);
  }, [live, recipe, recipeId, detailQuery.isError, detailQuery.error]);

  // RECIPE_NOT_FOUND(404)로 열리지 않으면 목록으로 돌아갈 때 최신 목록을 받도록 캐시를 무효화한다(errors.md)
  useEffect(() => {
    if (!live || !detailQuery.isError || recipeId === null) return;
    if (!isApiError(detailQuery.error) || detailQuery.error.code !== "RECIPE_NOT_FOUND") return;
    if (invalidatedNotFoundRef.current === recipeId) return;
    invalidatedNotFoundRef.current = recipeId;
    void queryClient.invalidateQueries({ queryKey: recipeKeys.savedAll() });
  }, [live, detailQuery.isError, detailQuery.error, recipeId, queryClient]);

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

  const handleMenuConfirm = ([action]: MenuAction[]) => {
    setIsMenuOpen(false);
    if (!effectiveRecipe) return;
    if (action === "SHARE") {
      reader.stop();
      pushForward(router, `${SHARED_RECIPES_PATH}/new?recipeId=${effectiveRecipe.id}`);
      return;
    }
    if (!live) {
      pushBack(router, RECIPE_HOME_PATH);
      return;
    }
    if (unsaveMutation.isPending) return;
    unsaveMutation.mutate(
      { recipeId: effectiveRecipe.id },
      {
        onSuccess: (data) => {
          reader.stop();
          track("recipe_unsaved", { save_source: "own" });
          if (!mountedRef.current) return;
          // 레시피 목록으로 옮겨 간 뒤 알린다. 장바구니 행도 지웠으면 그 사실을, 아니면 삭제만(#559)
          showFlashToast(
            data.cartRemovedCount > 0 ? CART_REMOVED_TOAST : "저장한 레시피를 삭제했어요",
            "success",
            RECIPE_HOME_PATH,
          );
          replaceBack(router, RECIPE_HOME_PATH);
        },
        onError: (error) => {
          if (isApiError(error) && error.code === "SAVED_RECIPE_NOT_FOUND") {
            // 이미 저장 목록에서 빠진 상태(멱등)라 성공과 같이 기록하고 목록으로 돌아간다
            reader.stop();
            track("recipe_unsaved", { save_source: "own" });
            if (mountedRef.current) replaceBack(router, RECIPE_HOME_PATH);
            return;
          }
          if (!mountedRef.current) return;
          trackErrorShown(error);
          toast.show(getErrorMessage(error));
          if (isApiError(error) && error.code === "RECIPE_NOT_FOUND") {
            reader.stop();
            replaceBack(router, RECIPE_HOME_PATH);
          }
        },
      },
    );
  };

  const isInvalidId = recipeId === null;
  const isNotFoundError =
    detailQuery.isError &&
    isApiError(detailQuery.error) &&
    detailQuery.error.code === "RECIPE_NOT_FOUND";

  if (live && !recipe && (isInvalidId || detailQuery.isError)) {
    return (
      <>
        <SubHeader backHref={RECIPE_HOME_PATH} />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="레시피를 불러오지 못했어요"
            description={
              isInvalidId
                ? getErrorMessageByCode("RECIPE_NOT_FOUND")
                : getErrorMessage(detailQuery.error)
            }
            action={
              <div className={styles.stateActions}>
                {!isInvalidId && !isNotFoundError && (
                  <Button onClick={() => void detailQuery.refetch()}>다시 시도</Button>
                )}
                <TextButton tone="neutral" onClick={() => pushBack(router, RECIPE_HOME_PATH)}>
                  레시피 홈으로
                </TextButton>
              </div>
            }
          />
        </main>
      </>
    );
  }

  const cookHref = effectiveRecipe
    ? mealPlanSlotId !== null
      ? `${recipePath(effectiveRecipe.id)}/cook?mealPlanSlotId=${mealPlanSlotId}`
      : `${recipePath(effectiveRecipe.id)}/cook`
    : null;

  return (
    <>
      <SubHeader
        title={effectiveRecipe?.title}
        isTitleLoading={!effectiveRecipe}
        right={
          <span ref={menuRef} className={styles.menuAnchor}>
            <IconButton
              icon={<MenuDotsVerticalIcon />}
              iconSize={16}
              label="더 보기"
              aria-haspopup="dialog"
              disabled={!effectiveRecipe || unsaveMutation.isPending}
              onClick={() => setIsMenuOpen(true)}
            />
          </span>
        }
      />

      <main className={styles.main}>
        <RecipeBody
          recipe={effectiveRecipe}
          playingStepNo={reader.playingStepNo}
          onPlay={handlePlay}
          onPlayFrom={handlePlayFrom}
          onStop={reader.stop}
        />
      </main>

      {isPlaying ? (
        <ReadingIndicator onStop={reader.stop} />
      ) : (
        <BottomBar className={styles.bottom}>
          {/* 요리 완료 → 재료 차감(p4.1.1.2) */}
          <Button
            disabled={!effectiveRecipe || unsaveMutation.isPending}
            onClick={() => {
              if (!cookHref) return;
              reader.stop();
              pushForward(router, cookHref);
            }}
          >
            요리 완료
          </Button>
        </BottomBar>
      )}

      {effectiveRecipe && (
        <SelectSheet<MenuAction>
          isOpen={isMenuOpen}
          onClose={() => setIsMenuOpen(false)}
          title={effectiveRecipe.title}
          truncateTitle
          options={[
            { value: "DELETE", label: "삭제하기", disabled: !effectiveRecipe.saved },
            { value: "SHARE", label: "공유하기", disabled: !effectiveRecipe.shareable },
          ]}
          defaultValues={initialMenuAction ? [initialMenuAction] : []}
          onConfirm={handleMenuConfirm}
          notice={
            !effectiveRecipe.shareable
              ? "직접 만든 레시피만 공유할 수 있어요. 이번 주 공유 글이 남아 있으면 다시 공유할 수 없어요."
              : undefined
          }
        />
      )}

      {hasOpenedCoach && effectiveRecipe && (
        <RecipeShareCoachSheet
          isOpen={coaching}
          onClose={closeCoach}
          title={effectiveRecipe.title}
          menuRef={menuRef}
          onDisplayed={coach.displayed}
        />
      )}

      <div className={styles.toastArea} aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}
