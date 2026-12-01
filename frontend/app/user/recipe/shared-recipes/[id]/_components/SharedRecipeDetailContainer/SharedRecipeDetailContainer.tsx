"use client";

import { useEffect, useRef, useState } from "react";
import Image from "next/image";

import { HeartIcon, MenuDotsVerticalIcon } from "@solar-icons/react/bold";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { SelectSheet } from "@/components/SelectSheet/SelectSheet";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { Toast } from "@/components/Toast/Toast";
import { useScreen } from "@/hooks/useScreen";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { type ClientEventProperties, track, trackErrorShown } from "@/lib/events";
import {
  useReportSharedRecipeMutation,
  useSharedRecipeQuery,
  useSharedRecipeSaveMutation,
} from "@/lib/queries/shared-recipes";

import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import { getSharedErrorMessage } from "../../../_lib/shared-feedback";
import {
  REPORT_REASONS,
  type ReportReason,
  type SharedRecipeDetail,
  toSharedRecipeDetail,
} from "../../_lib/shared-recipe-detail";

import styles from "./SharedRecipeDetailContainer.module.css";

type SharedRecipeDetailContainerProps = {
  /** 공유 레시피 상세(API 52). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: SharedRecipeDetail;
  sharedRecipeId?: number | null;
  live?: boolean;
  viewContext?: Omit<ClientEventProperties["shared_recipe_viewed"], "shared_recipe_id"> | null;
  /** 신고 시트를 처음부터 연다. 미리보기용 */
  initialReportOpen?: boolean;
  /** 부족한 재료 토스트를 처음부터 띄운다(장바구니에 담은 개수). 미리보기용 */
  initialCartAddedCount?: number;
};

/**
 * p4.1.4.1 공유 레시피 상세(완전 익명). 서브 헤더(← 제목 ⋮ 신고), 사진, 재료 준비(내 냉장고에 없는 재료는 빨간 테두리),
 * 만드는 방법(읽어 주기 없음, 남이 공유한 글이라 내 레시피 상세·생성 결과에만 둔다), Tips!, 하트 + 저장 수,
 * 아래 "레시피 저장"(부족한 재료는 장바구니로). 저장한 뒤에는 빨간 "저장 해제"로 바뀐다.
 * 하트와 아래 버튼은 같은 동작이다. 다시 누르면 저장 취소(저장 수 -1, 장바구니는 그대로)(domain-rules 7).
 * 저장할 때 장바구니에 담긴 재료가 있으면 "부족한 재료 N개를 장바구니에 담았어요" 토스트(0개면 안 띄움).
 * 상태: 기본 / 신고하기 시트 / 저장(하트 빨강, 저장 수 +1) / 저장 시 부족한 재료 토스트 / 스켈레톤(실제 라우트 처음 상태).
 */
export function SharedRecipeDetailContainer({
  recipe: previewRecipe,
  sharedRecipeId = null,
  live = false,
  viewContext = null,
  initialReportOpen = false,
  initialCartAddedCount,
}: SharedRecipeDetailContainerProps) {
  const query = useSharedRecipeQuery(sharedRecipeId, { enabled: live });
  const error = live && (sharedRecipeId === null || query.isError);
  const recipe =
    previewRecipe ?? (!error && query.data ? toSharedRecipeDetail(query.data) : undefined);
  const saveMutation = useSharedRecipeSaveMutation(sharedRecipeId ?? 0);
  const reportMutation = useReportSharedRecipeMutation(sharedRecipeId ?? 0);
  const busy = saveMutation.isPending || reportMutation.isPending;
  const requestLock = useRef(false);
  const [isReportOpen, setIsReportOpen] = useState(initialReportOpen);
  useScreen("shared_report", live && isReportOpen);
  const [savedOverride, setSavedOverride] = useState<boolean | null>(null);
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
      if (saved) toast.dismiss();
      return;
    }
    requestLock.current = true;
    try {
      const result = await saveMutation.mutateAsync(!saved);
      if (saved) {
        toast.dismiss();
        track("recipe_unsaved", { save_source: "shared" });
      } else if (result.cartAddedCount > 0) {
        toast.show({
          variant: "success",
          message: `부족한 재료 ${result.cartAddedCount}개를 장바구니에 담았어요`,
        });
      }
    } catch (failure) {
      showError(failure);
    } finally {
      requestLock.current = false;
    }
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

  return (
    <>
      <SubHeader
        title={recipe?.title}
        isTitleLoading={!recipe}
        right={
          <IconButton
            icon={<MenuDotsVerticalIcon />}
            iconSize={16}
            label="신고하기"
            aria-haspopup="dialog"
            disabled={!recipe || busy}
            onClick={() => setIsReportOpen(true)}
          />
        }
      />

      <main className={styles.main} aria-busy={busy || (!recipe && !error) || undefined}>
        {error ? (
          <EmptyState>
            <span role="alert">
              {sharedRecipeId === null
                ? getErrorMessageByCode("SHARED_RECIPE_NOT_FOUND")
                : getSharedErrorMessage(query.error)}
            </span>
            <br />
            {sharedRecipeId !== null && (
              <SmallButton onClick={() => void query.refetch()} disabled={query.isFetching}>
                다시 시도
              </SmallButton>
            )}
          </EmptyState>
        ) : (
          <>
            <div className={styles.photo}>
              {recipe?.imageUrl ? (
                // 공유 사진 API는 로그인 쿠키가 필요해 Next 이미지 최적화를 거치지 않는다
                <Image
                  src={recipe.imageUrl}
                  alt={`${recipe.title} 사진`}
                  fill
                  sizes="(max-width: 480px) 100vw, 480px"
                  priority
                  unoptimized
                  className={styles.image}
                />
              ) : recipe ? (
                <EmptyState>공유 사진을 표시할 수 없어요</EmptyState>
              ) : (
                <Skeleton width="100%" height="100%" radius="0" />
              )}
            </div>

            <RecipeBody recipe={recipe} className={styles.body} />

            {recipe && (
              <button
                type="button"
                className={styles.heart}
                aria-pressed={saved}
                disabled={busy}
                onClick={toggleSave}
              >
                <span className={styles.saveCount}>
                  {saveCount}
                  <span className={styles.srOnly}>명 저장</span>
                </span>
                <HeartIcon className={styles.heartIcon} aria-hidden="true" />
                <span className={styles.srOnly}>레시피 저장</span>
              </button>
            )}
          </>
        )}
      </main>

      <BottomBar
        bottomNotice="레시피 저장 시 부족한 재료는 장바구니로 들어가요"
        className={styles.bottom}
      >
        {/* 저장 전 파란 "레시피 저장", 저장 후 빨간 "저장 해제"(피그마 6115-8022) */}
        <Button tone={saved ? "danger" : "primary"} disabled={!recipe || busy} onClick={toggleSave}>
          {saved ? "저장 해제" : "레시피 저장"}
        </Button>
      </BottomBar>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value !== null && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>

      <SelectSheet<ReportReason>
        isOpen={isReportOpen}
        disabled={busy}
        onClose={() => setIsReportOpen(false)}
        title="레시피 신고하기"
        options={REPORT_REASONS}
        defaultValues={[]}
        tone="danger"
        confirmLabel="신고하기"
        onConfirm={handleReport}
      />
    </>
  );
}
