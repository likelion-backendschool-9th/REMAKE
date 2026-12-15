"use client";

import { useId } from "react";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Toast } from "@/components/Toast/Toast";

import { TabScreenHeader } from "../../../../_components/TabScreenHeader/TabScreenHeader";
import type { CartItem } from "../../_lib/cart";
import { CartItemRow } from "../CartItemRow/CartItemRow";
import { useCartContainer } from "./hook";

import styles from "./cartContainer.module.css";

const CART_PATH = "/user/cart/cart-items";

type CartContainerProps = {
  /** 장바구니 항목(API 45). 없으면 서버에서 조회한다. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  items?: CartItem[];
  /** 스켈레톤 미리보기에서도 서버 요청을 보내지 않는다 */
  isPreview?: boolean;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 처음 선택한 항목 id. 미리보기용 */
  initialSelectedIds?: number[];
  /** 삭제 모드로 시작. 미리보기용(p7-장바구니-항목 삭제) */
  initialDeleteMode?: boolean;
  /** 처음부터 레시피별 줄을 펼칠 재료 이름. 미리보기용(p7-장바구니-레시피 리스트 펼치기) */
  initialExpandedNames?: string[];
};

/**
 * p7 장바구니. 자동으로 담긴 재료(식단표 부족분·레시피 저장 시 보충 재료)를 고른 뒤 냉장고에 넣거나 지운다(domain-rules 7).
 * "재료 삭제"를 누르면 삭제 모드(체크가 빨강, 버튼은 "삭제 취소"·"N개의 재료 삭제", 피그마 5783-4620), 다시 누르면 돌아온다.
 * 상태: 불러오는 중 / 기본(p7-장바구니) / 항목 선택 / 항목 삭제 / 레시피 리스트 펼치기 / 빈 리스트.
 * 이름·단위가 같은 재료는 레시피가 달라도 한 줄로 묶는다(groupCartItems). 선택·건수는 묶은 줄 기준이고,
 * 서버에는 묶인 장바구니 항목 id를 모두 보낸다. 펼친 레시피별 줄의 [냉장고 추가]는 확인 없이 그 항목 하나만
 * 냉장고로 옮기기 API(47)로 보낸다(#559). 이동 이벤트(E82)는 서버가 남긴다. 수량 변경 화면은 없다(API 46은 서버에만 남음).
 * 상태와 동작은 ./hook.ts(useCartContainer), 요청은 ./api.ts에 있다.
 */
export function CartContainer({
  items: initialItems,
  notice,
  isPreview = false,
  initialSelectedIds = [],
  initialDeleteMode = false,
  initialExpandedNames = [],
}: CartContainerProps) {
  const selectAllId = useId();
  const {
    live,
    groups,
    isLoading,
    isBusy,
    isDisabled,
    isEmpty,
    isAllSelected,
    selectedCount,
    isDeleteMode,
    isGroupChecked,
    isExpanded,
    loadError,
    toast,
    toggle,
    toggleAll,
    toggleExpand,
    toggleDeleteMode,
    handleMoveToFridge,
    handleDelete,
    handleMoveRecipe,
  } = useCartContainer({
    initialItems,
    isPreview,
    initialSelectedIds,
    initialDeleteMode,
    initialExpandedNames,
  });

  return (
    <>
      <TabScreenHeader activeHref={CART_PATH} notice={notice} fetchNotice={live} />
      <main className={styles.main} aria-busy={isLoading || isBusy || undefined}>
        <div className={styles.band} aria-hidden="true" />

        <div className={styles.toolbar}>
          <label htmlFor={selectAllId} className={styles.selectAll}>
            <Checkbox
              id={selectAllId}
              checked={isAllSelected}
              onChange={toggleAll}
              disabled={isDisabled || isEmpty}
              // 삭제 모드에서는 항목 체크처럼 빨강
              tone={isDeleteMode ? "danger" : "primary"}
            />
            {/* 피그마 p7-장바구니-빈 리스트: 비었으면 건수 없이 "전체 선택" */}
            {isLoading || isEmpty ? "전체 선택" : `전체 선택(${groups.length}건)`}
          </label>
          <SmallButton
            tone="neutral"
            className={styles.deleteModeButton}
            disabled={isDisabled || isEmpty}
            aria-pressed={isDeleteMode}
            onClick={toggleDeleteMode}
          >
            {isDeleteMode ? "삭제 취소" : "재료 삭제"}
          </SmallButton>
        </div>

        {loadError ? (
          <ListErrorState
            className={styles.empty}
            message={loadError.message}
            onRetry={loadError.retry}
            isRetrying={loadError.isRetrying}
          />
        ) : isLoading ? (
          // 피그마 p7-장바구니-스켈레톤: "전체 선택" 줄 아래 회색 줄 두 개(50 칸 행, 간격 24)
          <div className={styles.skeletons}>
            <Skeleton width="100%" height="4.375rem" />
            <Skeleton width="100%" height="4.375rem" />
          </div>
        ) : isEmpty ? (
          <EmptyState className={styles.empty}>장바구니가 비어 있어요</EmptyState>
        ) : (
          <ul className={styles.list}>
            {groups.map((group) => (
              <li key={group.key}>
                <CartItemRow
                  group={group}
                  disabled={isDisabled}
                  isChecked={isGroupChecked(group)}
                  isDeleteMode={isDeleteMode}
                  isExpanded={isExpanded(group.key)}
                  onToggle={() => toggle(group)}
                  onToggleExpand={() => toggleExpand(group.key)}
                  onMoveRecipe={(id) => void handleMoveRecipe(group, id)}
                />
              </li>
            ))}
          </ul>
        )}
      </main>

      <BottomBar>
        {isDeleteMode ? (
          <Button tone="danger" disabled={isDisabled || selectedCount === 0} onClick={handleDelete}>
            {selectedCount > 0 ? `${selectedCount}개의 재료 삭제` : "재료 삭제"}
          </Button>
        ) : (
          <Button disabled={isDisabled || selectedCount === 0} onClick={handleMoveToFridge}>
            {selectedCount > 0 ? `${selectedCount}개의 재료 냉장고에 추가` : "냉장고에 추가"}
          </Button>
        )}
      </BottomBar>

      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value.message}
          </Toast>
        )}
      </div>
    </>
  );
}
