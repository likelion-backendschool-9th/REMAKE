"use client";

import { useEffect, useId, useRef, useState } from "react";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { Checkbox } from "@/components/Checkbox/Checkbox";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { ListErrorState } from "@/components/ListErrorState/ListErrorState";
import { MainHeader } from "@/components/MainHeader/MainHeader";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { MAIN_TABS, NOTIFICATIONS_HREF, SETTINGS_HREF } from "@/lib/navigation";
import { useCartItemsQuery, useCartMutation } from "@/lib/queries/cart";
import { useNoticeBarQuery } from "@/lib/queries/notifications";

import type { CartItem } from "../../_lib/cart";
import { CartAmountSheet } from "../CartAmountSheet/CartAmountSheet";
import { CartItemRow } from "../CartItemRow/CartItemRow";

import styles from "./CartContainer.module.css";

const CART_PATH = "/user/cart/cart-items";

type CartContainerProps = {
  /** 장바구니 항목(API 45). 없으면 공용 쿼리로 조회한다. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  items?: CartItem[];
  /** 스켈레톤 미리보기에서도 서버 요청을 보내지 않는다 */
  isPreview?: boolean;
  /** 가장 급한 알림 한 줄(API 43). 없으면 알림 띠를 그리지 않는다 */
  notice?: { message: string; unreadCount: number };
  /** 처음 선택한 항목 id. 미리보기용 */
  initialSelectedIds?: number[];
  /** 삭제 모드로 시작. 미리보기용(p7-장바구니-항목 삭제) */
  initialDeleteMode?: boolean;
  /** 처음부터 수량 변경 시트를 열 항목 id. 미리보기용(p7-장바구니-수량 변경) */
  initialAmountId?: number;
};

/**
 * p7 장바구니. 자동으로 담긴 재료(식단표 부족분·레시피 저장 시 보충 재료)를 고른 뒤 냉장고에 넣거나 지운다(domain-rules 7).
 * "선택 삭제"를 누르면 삭제 모드(체크가 빨강, 버튼은 "삭제 해제"·"N개의 재료 삭제"), 다시 누르면 돌아온다.
 * 상태: 불러오는 중 / 기본(p7-장바구니) / 항목 선택 / 항목 삭제 / 수량 변경 시트 / 빈 리스트.
 */
export function CartContainer({
  items: initialItems,
  notice,
  isPreview = false,
  initialSelectedIds = [],
  initialDeleteMode = false,
  initialAmountId,
}: CartContainerProps) {
  const selectAllId = useId();
  // 미리보기는 props와 로컬 상태만 쓰며 HTTP 요청·이벤트를 보내지 않는다.
  const live = !isPreview && initialItems === undefined;
  const query = useCartItemsQuery({ enabled: live });
  const mutation = useCartMutation();
  const requestLock = useRef(false);
  const [localItems, setItems] = useState(initialItems ?? []);
  const items = live ? (query.data?.items ?? []) : localItems;
  const isLoading = live ? query.isPending : initialItems === undefined;
  const isBusy = mutation.isPending;
  const hasError = live && query.isError;
  const isDisabled = isLoading || isBusy || hasError;

  const noticeBar = useNoticeBarQuery({
    enabled: live && notice === undefined,
  });
  const bannerNotice = notice ?? noticeBar.notice;

  const [selectedIds, setSelectedIds] = useState<ReadonlySet<number>>(
    () => new Set(initialSelectedIds),
  );
  const [isDeleteMode, setIsDeleteMode] = useState(initialDeleteMode);
  const [amountId, setAmountId] = useState<number | null>(initialAmountId ?? null);
  const toast = useTimedToast<{ variant: "success" | "error"; message: string }>();
  const viewedTracked = useRef(false);
  useEffect(() => {
    if (!live || !query.data || viewedTracked.current) return;
    viewedTracked.current = true;
    track("cart_viewed", { item_count: query.data.items.length });
  }, [live, query.data]);
  useEffect(() => {
    if (live && query.error) trackErrorShown(query.error);
  }, [live, query.error]);

  const isEmpty = !isLoading && items.length === 0;
  const selectedCount = items.filter((item) => selectedIds.has(item.id)).length;
  const isAllSelected = items.length > 0 && selectedCount === items.length;
  const amountItem = items.find((item) => item.id === amountId) ?? null;

  const toggle = (id: number) =>
    setSelectedIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  const toggleAll = () =>
    setSelectedIds(isAllSelected ? new Set() : new Set(items.map((item) => item.id)));

  const removeSelected = () => {
    setItems((prev) => prev.filter((item) => !selectedIds.has(item.id)));
    setSelectedIds(new Set());
  };

  const showError = (error: unknown) => {
    trackErrorShown(error);
    toast.show({ variant: "error", message: getErrorMessage(error) });
  };

  const handleMoveToFridge = async () => {
    if (requestLock.current || isDisabled || selectedCount === 0) return;
    if (!live) {
      removeSelected();
      toast.show({ variant: "success", message: `냉장고에 ${selectedCount}개 넣었어요` });
      return;
    }
    requestLock.current = true;
    try {
      const ids = items.filter((item) => selectedIds.has(item.id)).map((item) => item.id);
      const data = await mutation.mutateAsync({ type: "move", ids });
      setSelectedIds(new Set());
      if (data.type === "move")
        toast.show({
          variant: "success",
          message: `냉장고에 ${data.result.addedCount}개 넣었어요`,
        });
    } catch (error) {
      showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  const handleDelete = async () => {
    if (requestLock.current || isDisabled || selectedCount === 0) return;
    if (!live) {
      removeSelected();
      setIsDeleteMode(false);
      return;
    }
    requestLock.current = true;
    const ids = items.filter((item) => selectedIds.has(item.id)).map((item) => item.id);
    const wasSelectAll = isAllSelected;
    try {
      await mutation.mutateAsync({ type: "delete", ids });
      setSelectedIds(new Set());
      setIsDeleteMode(false);
      track("cart_items_deleted", { deleted_count: ids.length, was_select_all: wasSelectAll });
    } catch (error) {
      showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  const handleAmount = async (amount: number) => {
    if (!amountItem || requestLock.current || isDisabled) return;
    if (!live) {
      setItems((prev) => prev.map((item) => (item.id === amountId ? { ...item, amount } : item)));
      setAmountId(null);
      return;
    }
    requestLock.current = true;
    try {
      await mutation.mutateAsync({ type: "amount", id: amountItem.id, amount });
      setAmountId(null);
      track("cart_amount_changed", {});
    } catch (error) {
      showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  return (
    <>
      <MainHeader
        tabs={MAIN_TABS}
        activeHref={CART_PATH}
        settingsHref={SETTINGS_HREF}
        notice={bannerNotice && { ...bannerNotice, href: NOTIFICATIONS_HREF }}
        isNoticeLoading={noticeBar.isLoading}
      />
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
            {isLoading || isEmpty ? "전체 선택" : `전체 선택(${items.length}건)`}
          </label>
          <SmallButton
            tone="neutral"
            disabled={isDisabled || isEmpty}
            aria-pressed={isDeleteMode}
            onClick={() => setIsDeleteMode((prev) => !prev)}
          >
            {isDeleteMode ? "삭제 해제" : "선택 삭제"}
          </SmallButton>
        </div>

        {hasError ? (
          <ListErrorState
            className={styles.empty}
            message={getErrorMessage(query.error)}
            onRetry={() => void query.refetch()}
            isRetrying={query.isFetching}
          />
        ) : isLoading ? (
          // 피그마 p7-장바구니-스켈레톤: "전체 선택" 줄 아래 28에 회색 줄 두 개(44, 간격 24)
          <div className={styles.skeletons}>
            <Skeleton width="100%" height="2.75rem" />
            <Skeleton width="100%" height="2.75rem" />
          </div>
        ) : isEmpty ? (
          <EmptyState className={styles.empty}>장바구니가 비어있습니다</EmptyState>
        ) : (
          <ul className={styles.list}>
            {items.map((item) => (
              <li key={item.id}>
                <CartItemRow
                  item={item}
                  disabled={isDisabled}
                  isChecked={selectedIds.has(item.id)}
                  isDeleteMode={isDeleteMode}
                  onToggle={() => toggle(item.id)}
                  onChangeAmount={() => setAmountId(item.id)}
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

      <CartAmountSheet
        item={amountItem}
        isPending={isBusy}
        onClose={() => setAmountId(null)}
        onConfirm={handleAmount}
      />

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
