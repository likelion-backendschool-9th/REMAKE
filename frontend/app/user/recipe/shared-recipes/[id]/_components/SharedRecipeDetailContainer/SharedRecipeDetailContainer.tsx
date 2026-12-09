"use client";

import { useEffect, useRef, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { HeartIcon, MenuDotsVerticalIcon } from "@solar-icons/react/bold";
import { FlagIcon } from "@solar-icons/react/outline";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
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
import { replaceBack, replaceTab } from "@/lib/nav-transition";
import { CART_REMOVED_TOAST } from "@/lib/queries/cart";
import {
  useDeleteSharedRecipeMutation,
  useReportSharedRecipeMutation,
  useSharedRecipeQuery,
  useSharedRecipeSaveMutation,
} from "@/lib/queries/shared-recipes";

import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import { SHARED_RECIPES_PATH, sharedRecipeEditPath } from "../../../../_lib/recipe";
import { getSharedErrorMessage } from "../../../_lib/shared-feedback";
import {
  DELETE_SHARED_RECIPE_MESSAGE,
  DELETE_SHARED_RECIPE_TITLE,
  OWNER_MENU_ACTIONS,
  type OwnerMenuAction,
  REPORT_REASONS,
  type ReportReason,
  type SharedRecipeDetail,
  toSharedRecipeDetail,
} from "../../_lib/shared-recipe-detail";
import { SaveBurst } from "../SaveBurst/SaveBurst";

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

/**
 * p4.1.4.1 공유 레시피 상세(완전 익명). 서브 헤더(← 제목 + 오른쪽 깃발 신고, 내 글이면 ⋮ "내 공유 레시피"), 사진, 재료 준비(내 냉장고에 없는 재료는 빨간 테두리),
 * 만드는 방법(읽어 주기 없음, 남이 공유한 글이라 내 레시피 상세·생성 결과에만 둔다), Tips!, 하트 + 저장 수,
 * 아래 "레시피 저장"(부족한 재료는 장바구니로). 저장한 뒤에는 빨간 "저장 해제"로 바뀐다.
 * 하트는 저장 수만 보여 주고 누를 수 없다. 저장은 아래 버튼으로만 한다. 저장에 성공하면 하트에 피그마 그라데이션 색이 차오르고
 * 화면 가운데 하트 버스트가 한 번 나온다(SaveBurst). 다시 누르면 저장 취소(저장 수 -1). 서버가 그 레시피로 담긴 내 장바구니 행도 지운다(#558).
 * 저장할 때 장바구니에 담긴 재료가 있으면 "부족한 재료 N개를 장바구니에 담았어요" 토스트(0개면 안 띄움).
 * 저장 취소로 장바구니 행이 지워졌으면 "레시피와 연결된 장바구니 재료를 삭제했어요" 토스트(0개면 남은 토스트만 내림, #559).
 * 작성자(canDelete, p4.1.4.2)는 ⋮가 "내 공유 레시피" 시트(공유 레시피 삭제·수정)이고 하트·아래 저장 버튼은 없다.
 * 삭제 확인 뒤 공개 목록으로 나간다. 수정은 p4.1.4.2.1로 간다.
 * 상태: 기본 / 신고하기 시트 / 저장(하트 그라데이션, 저장 수 +1) / 저장 시 부족한 재료 토스트 / 스켈레톤(실제 라우트 처음 상태)
 * / 내 공유 레시피 상세 / 내 공유 레시피 상세-삭제.
 */
export function SharedRecipeDetailContainer({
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
}: SharedRecipeDetailContainerProps) {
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

  return (
    <>
      <SubHeader
        title={recipe?.title ?? (error ? "공유 레시피" : undefined)}
        isTitleLoading={!recipe && !error}
        right={
          !error && recipe ? (
            // 남의 글은 피그마 신고 깃발(solar flag outline 24), 내 글은 수정·삭제 메뉴라 더보기(⋮ 16)를 둔다
            <IconButton
              icon={canDelete ? <MenuDotsVerticalIcon /> : <FlagIcon />}
              iconSize={canDelete ? 16 : 24}
              label={canDelete ? "내 공유 레시피" : "신고하기"}
              aria-haspopup="dialog"
              disabled={!recipe || busy}
              onClick={() => {
                if (canDelete) setIsOwnerMenuOpen(true);
                else setIsReportOpen(true);
              }}
            />
          ) : undefined
        }
      />

      <main
        className={styles.main}
        data-owner={canDelete || undefined}
        aria-busy={busy || (!recipe && !error) || undefined}
      >
        {error ? (
          <EmptyState>
            <span role="alert">
              {sharedRecipeId === null
                ? getErrorMessageByCode("SHARED_RECIPE_NOT_FOUND")
                : getSharedErrorMessage(query.error)}
            </span>
            <br />
            {sharedRecipeId !== null && !query.isHidden && (
              <SmallButton onClick={() => void query.refetch()} disabled={query.isFetching}>
                다시 시도
              </SmallButton>
            )}
            {query.isHidden && (
              <SmallButton onClick={() => replaceBack(router, SHARED_RECIPES_PATH)}>
                공유 레시피로 돌아가기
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

            {/* 저장 수 표시만 한다(누를 수 없음). 저장하면 회색 하트 위에 피그마 그라데이션 하트가 튀어 오르며 덮는다 */}
            {recipe && !canDelete && (
              <div className={styles.heart} data-saved={saved || undefined}>
                <span className={styles.saveCount}>
                  {saveCount}
                  <span className={styles.srOnly}>명 저장</span>
                </span>
                <span className={styles.heartIcon} aria-hidden="true">
                  <HeartIcon className={styles.heartEmpty} />
                  <Image
                    src="/images/recipe/save-heart.svg"
                    alt=""
                    width={40}
                    height={40}
                    // 버스트 하트와 같은 파일이라 미리 받아 두면 처음 저장할 때 버스트 하트가 늦게 뜨지 않는다
                    loading="eager"
                    className={styles.heartFilled}
                  />
                </span>
              </div>
            )}
          </>
        )}
      </main>

      {/* 작성자 상세(p4.1.4.2)에는 하트와 하단 저장 바가 없다 */}
      {!canDelete && !error && (
        <BottomBar
          bottomNotice="레시피 저장 시 부족한 재료는 장바구니로 들어가요"
          className={styles.bottom}
        >
          {/* 저장 전 파란 "레시피 저장", 저장 후 빨간 "저장 해제"(피그마 6115-8022) */}
          <Button
            tone={saved ? "danger" : "primary"}
            disabled={!recipe || busy}
            onClick={toggleSave}
          >
            {saved ? "저장 해제" : "레시피 저장"}
          </Button>
        </BottomBar>
      )}

      {burstKey !== null && <SaveBurst key={burstKey} onDone={() => setBurstKey(null)} />}

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value !== null && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>

      {canDelete ? (
        <SelectSheet<OwnerMenuAction>
          isOpen={isOwnerMenuOpen}
          disabled={busy}
          onClose={() => setIsOwnerMenuOpen(false)}
          title="내 공유 레시피"
          options={OWNER_MENU_ACTIONS.map((option) => ({
            ...option,
            disabled: option.value === "edit" ? !canEdit : !canDelete,
          }))}
          defaultValues={[]}
          confirmLabel="다음"
          onConfirm={handleOwnerConfirm}
        />
      ) : (
        <SelectSheet<ReportReason>
          isOpen={isReportOpen && Boolean(recipe) && !error}
          disabled={busy}
          onClose={() => setIsReportOpen(false)}
          title="레시피 신고하기"
          options={REPORT_REASONS}
          defaultValues={[]}
          tone="danger"
          confirmLabel="신고하기"
          onConfirm={handleReport}
        />
      )}

      <ConfirmModal
        isOpen={isDeleteOpen && canDelete && Boolean(recipe) && !error}
        onClose={() => setIsDeleteOpen(false)}
        onConfirm={() => void handleDeleteConfirm()}
        title={DELETE_SHARED_RECIPE_TITLE}
        message={DELETE_SHARED_RECIPE_MESSAGE}
        confirmLabel="삭제하기"
        tone="danger"
        isPending={deleteMutation.isPending}
      />
    </>
  );
}
