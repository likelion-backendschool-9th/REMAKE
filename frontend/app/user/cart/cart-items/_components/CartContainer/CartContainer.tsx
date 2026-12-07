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

import { type CartGroup, type CartItem, groupCartItems } from "../../_lib/cart";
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
  const [expandedKeys, setExpandedKeys] = useState<ReadonlySet<string>>(
    () =>
      new Set(
        groupCartItems(initialItems ?? [])
          .filter((group) => initialExpandedNames.includes(group.name))
          .map((group) => group.key),
      ),
  );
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

  const groups = groupCartItems(items);
  const isGroupChecked = (group: CartGroup) =>
    group.items.every((item) => selectedIds.has(item.id));
  const selectedGroups = groups.filter(isGroupChecked);
  const selectedCount = selectedGroups.length;
  const isEmpty = !isLoading && items.length === 0;
  const isAllSelected = groups.length > 0 && selectedCount === groups.length;
  /** 서버에 보낼 장바구니 항목 id(선택한 묶음의 항목 전부) */
  const selectedItemIds = () =>
    selectedGroups.flatMap((group) => group.items.map((item) => item.id));

  const toggle = (group: CartGroup) => {
    const checked = isGroupChecked(group);
    setSelectedIds((prev) => {
      const next = new Set(prev);
      for (const item of group.items) {
        if (checked) next.delete(item.id);
        else next.add(item.id);
      }
      return next;
    });
  };

  const toggleExpand = (key: string) =>
    setExpandedKeys((prev) => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });

  const toggleAll = () =>
    setSelectedIds(isAllSelected ? new Set() : new Set(items.map((item) => item.id)));

  /** 없어진 묶음의 펼침 상태를 지운다. 같은 재료가 다시 담겨도 접힌 채로 보이게 */
  const collapse = (keys: readonly string[]) =>
    setExpandedKeys((prev) => {
      const next = new Set(prev);
      for (const key of keys) next.delete(key);
      return next;
    });

  const removeSelected = () => {
    const ids = new Set(selectedItemIds());
    setItems((prev) => prev.filter((item) => !ids.has(item.id)));
    setSelectedIds(new Set());
    collapse(selectedGroups.map((group) => group.key));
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
    const movedKeys = selectedGroups.map((group) => group.key);
    try {
      const data = await mutation.mutateAsync({ type: "move", ids: selectedItemIds() });
      setSelectedIds(new Set());
      collapse(movedKeys);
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
    // 이벤트 deleted_count는 지금처럼 지운 장바구니 항목 수(M12 보조 지표가 항목 수 기준)
    const ids = selectedItemIds();
    const wasSelectAll = isAllSelected;
    const deletedKeys = selectedGroups.map((group) => group.key);
    try {
      await mutation.mutateAsync({ type: "delete", ids });
      setSelectedIds(new Set());
      collapse(deletedKeys);
      setIsDeleteMode(false);
      track("cart_items_deleted", { deleted_count: ids.length, was_select_all: wasSelectAll });
    } catch (error) {
      showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  // 레시피별 줄 하나(장바구니 항목 하나)만 냉장고로 옮긴다. 실패하면 목록을 그대로 두고 오류 토스트.
  // 항목이 이미 없으면(CART_ITEM_NOT_FOUND) 공용 mutation이 목록을 다시 받는다
  const handleMoveRecipe = async (group: CartGroup, id: number) => {
    if (requestLock.current || isDisabled) return;
    const forget = () => {
      setSelectedIds((prev) => {
        const next = new Set(prev);
        next.delete(id);
        return next;
      });
      // 마지막 줄을 옮기면 재료 줄이 사라지므로 펼침도 지운다
      if (group.items.length === 1) collapse([group.key]);
    };
    if (!live) {
      setItems((prev) => prev.filter((item) => item.id !== id));
      forget();
      toast.show({ variant: "success", message: "냉장고에 1개 넣었어요" });
      return;
    }
    requestLock.current = true;
    try {
      const data = await mutation.mutateAsync({ type: "move", ids: [id] });
      forget();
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
            {isLoading || isEmpty ? "전체 선택" : `전체 선택(${groups.length}건)`}
          </label>
          <SmallButton
            tone="neutral"
            className={styles.deleteModeButton}
            disabled={isDisabled || isEmpty}
            aria-pressed={isDeleteMode}
            onClick={() => setIsDeleteMode((prev) => !prev)}
          >
            {isDeleteMode ? "삭제 취소" : "재료 삭제"}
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
          // 피그마 p7-장바구니-스켈레톤: "전체 선택" 줄 아래 회색 줄 두 개(50 칸 행, 간격 24)
          <div className={styles.skeletons}>
            <Skeleton width="100%" height="4.375rem" />
            <Skeleton width="100%" height="4.375rem" />
          </div>
        ) : isEmpty ? (
          <EmptyState className={styles.empty}>장바구니가 비어있습니다</EmptyState>
        ) : (
          <ul className={styles.list}>
            {groups.map((group) => (
              <li key={group.key}>
                <CartItemRow
                  group={group}
                  disabled={isDisabled}
                  isChecked={isGroupChecked(group)}
                  isDeleteMode={isDeleteMode}
                  isExpanded={expandedKeys.has(group.key)}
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
