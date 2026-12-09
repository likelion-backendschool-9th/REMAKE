"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { AltArrowRightIcon } from "@solar-icons/react/linear";
import { useQueryClient } from "@tanstack/react-query";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { IconButton } from "@/components/IconButton/IconButton";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { ResultState } from "@/components/ResultState/ResultState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextButton } from "@/components/TextButton/TextButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { isApiError } from "@/lib/api/errors";
import { buildFridgeAfterCookHref, type CookCompletePayload } from "@/lib/cook-feedback";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { pushBack, replaceBack } from "@/lib/nav-transition";
import {
  type CookRequestBody,
  type CookRequestItemData,
  recipeKeys,
  useCookPreviewQuery,
  useCookRecipeMutation,
} from "@/lib/queries/recipes";

import { RECIPE_HOME_PATH } from "../../../../../_lib/recipe";
import { type CookItem, type CookPreview, formatCookAmount, toCookPreview } from "../../_lib/cook";
import { CookAmountSheet } from "../CookAmountSheet/CookAmountSheet";

import styles from "./CookContainer.module.css";

type CookContainerProps = {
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

/**
 * p4.1.1.2 레시피 사용 후 재료 차감. "총 N개의 재료를 차감해 주세요", 내가 가진 레시피 재료를 체크하고
 * ">"로 뺄 양을 고친 뒤 "N개의 재료 차감하기"(N = 체크한 수, API 32). 물·꼬집·약간은 서버가 빼고 준다(domain-rules 4).
 * 처음에는 모두 체크한다. 레시피대로 요리를 마치고 오는 화면이라 레시피 재료를 냉장고에서 썼다고 보고,
 * 쓰지 않은 재료만 사용자가 해제한다. 모두 해제하면 버튼이 "요리 완료"가 된다(API 32는 빈 items를 차감 없는 요리 완료로 받음).
 * ">"를 누르면 뺄 양 시트(CookAmountSheet)에서 양을 고친다. 고친 양으로 확인하면 그 재료는 체크한다(쓴 재료로 봄).
 * 상태: 기본(모두 체크) / 일부 해제 / 뺄 양 시트 / 스켈레톤(실제 라우트 처음 상태) / 잘못된 주소·불러오기 실패.
 */
export function CookContainer({
  preview,
  recipeId = null,
  mealPlanSlotId = null,
  initialCheckedIds,
  initialEditingId,
  onCookSuccess,
  live = false,
}: CookContainerProps) {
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

  if (live && !preview && (isInvalidId || previewQuery.isError)) {
    return (
      <>
        <SubHeader backHref={RECIPE_HOME_PATH} />
        <main className={styles.state}>
          <ResultState
            variant="error"
            title="차감할 재료를 불러오지 못했어요"
            description={
              isInvalidId
                ? getErrorMessageByCode("RECIPE_NOT_FOUND")
                : getErrorMessage(previewQuery.error)
            }
            action={
              <div className={styles.stateActions}>
                {!isInvalidId && !isNotFoundError && (
                  <Button onClick={() => void previewQuery.refetch()}>다시 시도</Button>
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

  return (
    <>
      <SubHeader />
      <main className={styles.main}>
        <div className={styles.heading}>
          {effectivePreview ? (
            <h1 className={styles.title}>
              총 {effectivePreview.items.length}개의 재료를 차감해 주세요
            </h1>
          ) : (
            <Skeleton width="13.75rem" height="1.25rem" />
          )}
          <p className={styles.description}>이번 레시피에 사용된 재료들을 선택해서 제거해 주세요</p>
        </div>

        {effectivePreview ? (
          effectivePreview.items.length === 0 ? (
            <EmptyState className={styles.empty}>
              냉장고에 차감할 재료가 없어요. 바로 요리 완료를 눌러 주세요
            </EmptyState>
          ) : (
            <ul className={styles.list}>
              {effectivePreview.items.map((item) => (
                <li key={item.ingredientId} className={styles.item}>
                  <label className={styles.check}>
                    <Checkbox
                      checked={!unchecked.has(item.ingredientId)}
                      onChange={() => toggle(item.ingredientId)}
                      disabled={cookMutation.isPending}
                      aria-label={item.name}
                    />
                    <IngredientRow
                      name={item.name}
                      imageSrc={item.imageUrl}
                      imageFrame="square"
                      trailing={
                        <span className={styles.amount}>
                          {formatCookAmount({
                            ...item,
                            amount: amountOf(item),
                            approximate:
                              !editedAmounts.has(item.ingredientId) && Boolean(item.approximate),
                          })}
                        </span>
                      }
                      className={styles.row}
                    />
                  </label>
                  <IconButton
                    icon={<AltArrowRightIcon />}
                    iconSize={20}
                    label={`${item.name} 차감할 양 바꾸기`}
                    aria-haspopup="dialog"
                    disabled={cookMutation.isPending}
                    onClick={() => setEditingId(item.ingredientId)}
                    className={styles.edit}
                  />
                </li>
              ))}
            </ul>
          )
        ) : (
          <div className={styles.skeletons} aria-busy="true">
            <Skeleton width="100%" height="4.125rem" />
            <Skeleton width="100%" height="4.125rem" />
          </div>
        )}
      </main>

      <BottomBar>
        <Button disabled={!effectivePreview || cookMutation.isPending} onClick={handleDeduct}>
          {checkedCount > 0 ? `${checkedCount}개의 재료 차감하기` : "요리 완료"}
        </Button>
      </BottomBar>

      <CookAmountSheet
        item={editingItem}
        amount={editingItem ? amountOf(editingItem) : null}
        onClose={() => setEditingId(null)}
        onConfirm={handleAmountConfirm}
      />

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
