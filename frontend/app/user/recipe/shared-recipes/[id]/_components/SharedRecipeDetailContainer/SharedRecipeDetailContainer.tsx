"use client";

import Image from "next/image";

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

import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import {
  DELETE_SHARED_RECIPE_MESSAGE,
  DELETE_SHARED_RECIPE_TITLE,
  OWNER_MENU_ACTIONS,
  type OwnerMenuAction,
  REPORT_REASONS,
  type ReportReason,
} from "../../_lib/shared-recipe-detail";
import { SaveBurst } from "../SaveBurst/SaveBurst";
import { type SharedRecipeDetailContainerOptions, useSharedRecipeDetailContainer } from "./hook";

import styles from "./sharedRecipeDetailContainer.module.css";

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
export function SharedRecipeDetailContainer(props: SharedRecipeDetailContainerOptions) {
  const {
    recipe,
    loadError,
    canDelete,
    canEdit,
    busy,
    saved,
    saveCount,
    toggleSave,
    openMenu,
    isOwnerMenuOpen,
    closeOwnerMenu,
    handleOwnerConfirm,
    isReportOpen,
    closeReport,
    handleReport,
    isDeleteOpen,
    closeDelete,
    handleDeleteConfirm,
    isDeleting,
    burstKey,
    clearBurst,
    toast,
  } = useSharedRecipeDetailContainer(props);
  const error = loadError !== null;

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
              onClick={openMenu}
            />
          ) : undefined
        }
      />

      <main
        className={styles.main}
        data-owner={canDelete || undefined}
        aria-busy={busy || (!recipe && !error) || undefined}
      >
        {loadError ? (
          <EmptyState>
            <span role="alert">{loadError.message}</span>
            <br />
            {loadError.retry && (
              <SmallButton onClick={loadError.retry} disabled={loadError.isRetrying}>
                다시 시도
              </SmallButton>
            )}
            {loadError.backToList && (
              <SmallButton onClick={loadError.backToList}>공유 레시피로 돌아가기</SmallButton>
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

      {burstKey !== null && <SaveBurst key={burstKey} onDone={clearBurst} />}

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
          onClose={closeOwnerMenu}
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
          onClose={closeReport}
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
        onClose={closeDelete}
        onConfirm={() => void handleDeleteConfirm()}
        title={DELETE_SHARED_RECIPE_TITLE}
        message={DELETE_SHARED_RECIPE_MESSAGE}
        confirmLabel="삭제하기"
        tone="danger"
        isPending={isDeleting}
      />
    </>
  );
}
