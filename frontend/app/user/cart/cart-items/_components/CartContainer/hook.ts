import { useEffect, useRef, useState } from "react";

import { type QueryClient, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { type CartItemsData, cartKeys } from "@/api/cart";
import { isApiError } from "@/api/client";
import { ingredientKeys } from "@/api/ingredients";
import { notificationKeys } from "@/api/notifications";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";

import { type CartGroup, type CartItem, groupCartItems } from "../../_lib/cart";
import { deleteCartItems, fetchCartItems, moveCartItemsToFridge } from "./api";

type CartAction = { type: "delete" | "move"; ids: number[] };

/** API 45. 레시피 저장·공유 저장·식단표와 같은 키(cartKeys)로 최신 목록을 받는다 */
function useCartItemsQuery(enabled: boolean) {
  return useQuery({
    queryKey: cartKeys.items(),
    queryFn: ({ signal }) => fetchCartItems(signal),
    enabled,
  });
}

type CartRow = CartItemsData["items"][number];

/** 캐시 목록에서 ids 행을 뺀다. 뺀 행과 원래 자리를 돌려준다(실패 때 되돌리기용) */
function removeCartRows(queryClient: QueryClient, ids: readonly number[]) {
  const removed: { index: number; row: CartRow }[] = [];
  queryClient.setQueryData<CartItemsData>(cartKeys.items(), (prev) => {
    if (!prev) return prev;
    prev.items.forEach((row, index) => {
      if (ids.includes(row.id)) removed.push({ index, row });
    });
    return { ...prev, items: prev.items.filter((row) => !ids.includes(row.id)) };
  });
  return removed;
}

/** removeCartRows로 뺀 행을 원래 자리에 다시 넣는다. 그사이 다시 받은 목록에 이미 있으면 넣지 않는다 */
function restoreCartRows(queryClient: QueryClient, removed: ReturnType<typeof removeCartRows>) {
  queryClient.setQueryData<CartItemsData>(cartKeys.items(), (prev) => {
    if (!prev) return prev;
    const items = [...prev.items];
    for (const { index, row } of removed) {
      if (!items.some((item) => item.id === row.id)) items.splice(index, 0, row);
    }
    return { ...prev, items };
  });
}

/**
 * API 47·48(냉장고로 옮기기·선택 삭제).
 * 선택 삭제는 지울 행을 화면이 알므로 누르자마자 캐시에서 빼고, 실패하면 그 행만 원래 자리에 되돌린다.
 * 냉장고로 옮기기는 옮겨진 행을 서버가 정하므로 응답 뒤에 성공한 행만 뺀다
 */
function useCartMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (action: CartAction) => {
      if (action.type === "move") {
        return { type: "move" as const, result: await moveCartItemsToFridge(action.ids) };
      }
      await deleteCartItems(action.ids);
      return { type: "delete" as const };
    },
    onMutate: async (action) => {
      if (action.type !== "delete") return { removed: [] };
      // 먼저 시작한 조회가 지운 행을 되살리지 않도록 취소한다
      await queryClient.cancelQueries({ queryKey: cartKeys.items() });
      return { removed: removeCartRows(queryClient, action.ids) };
    },
    onSuccess: async (_data, action) => {
      // 변경 전 시작한 조회가 성공 결과를 덮어쓰지 않도록 취소한다.
      await queryClient.cancelQueries({ queryKey: cartKeys.items() });
      removeCartRows(queryClient, action.ids);
      const refetch = Promise.all([
        queryClient.invalidateQueries({ queryKey: cartKeys.all }),
        ...(action.type === "move"
          ? [
              queryClient.invalidateQueries({ queryKey: ingredientKeys.lists() }),
              queryClient.invalidateQueries({ queryKey: ingredientKeys.summary() }),
              // 임박 재료는 냉장고로 옮긴 직후 임박 알림이 생긴다(#621)
              queryClient.invalidateQueries({ queryKey: notificationKeys.summary() }),
            ]
          : []),
      ]);
      // 선택 삭제는 행을 이미 뺐으므로 다시 받기를 기다리지 않는다(버튼이 왕복 한 번 뒤에 풀린다)
      if (action.type === "move") await refetch;
    },
    onError: (error, _action, context) => {
      if (context) restoreCartRows(queryClient, context.removed);
      if (isApiError(error) && error.code === "CART_ITEM_NOT_FOUND") {
        void queryClient.invalidateQueries({ queryKey: cartKeys.all });
      }
    },
  });
}

type UseCartContainerOptions = {
  /** 미리보기(app/dev)에서 넘기는 항목. 없으면 서버에서 조회한다 */
  initialItems?: CartItem[];
  isPreview: boolean;
  initialSelectedIds: number[];
  initialDeleteMode: boolean;
  initialExpandedNames: string[];
};

/**
 * 장바구니 화면의 상태와 동작. 조회·변경 쿼리, 선택·펼침·삭제 모드 상태, 버튼 핸들러, 화면 진입·오류 이벤트를 맡는다.
 * 미리보기(live=false)는 props와 로컬 상태만 쓰며 HTTP 요청·이벤트를 보내지 않는다.
 */
export function useCartContainer({
  initialItems,
  isPreview,
  initialSelectedIds,
  initialDeleteMode,
  initialExpandedNames,
}: UseCartContainerOptions) {
  const live = !isPreview && initialItems === undefined;
  const query = useCartItemsQuery(live);
  const mutation = useCartMutation();
  const requestLock = useRef(false);
  const [localItems, setItems] = useState(initialItems ?? []);
  const items = live ? (query.data?.items ?? []) : localItems;
  const isLoading = live ? query.isPending : initialItems === undefined;
  const isBusy = mutation.isPending;
  const hasError = live && query.isError;
  const isDisabled = isLoading || isBusy || hasError;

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

  const toggleDeleteMode = () => setIsDeleteMode((prev) => !prev);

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
    // 누르자마자 행을 빼고(useCartMutation onMutate) 삭제 모드를 닫는다.
    // 실패하면 행과 함께 선택·삭제 모드도 누르기 전으로 되돌린다(요청 중에는 버튼이 꺼져 있어 그사이 바뀐 것이 없다)
    const previousSelectedIds = selectedIds;
    setSelectedIds(new Set());
    setIsDeleteMode(false);
    try {
      await mutation.mutateAsync({ type: "delete", ids });
      collapse(deletedKeys);
      track("cart_items_deleted", { deleted_count: ids.length, was_select_all: wasSelectAll });
    } catch (error) {
      setSelectedIds(previousSelectedIds);
      setIsDeleteMode(true);
      showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  // 레시피별 줄 하나(장바구니 항목 하나)만 냉장고로 옮긴다. 실패하면 목록을 그대로 두고 오류 토스트.
  // 항목이 이미 없으면(CART_ITEM_NOT_FOUND) useCartMutation이 목록을 다시 받는다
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

  return {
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
    isExpanded: (key: string) => expandedKeys.has(key),
    /** 목록 조회 실패. 다시 시도 버튼에 쓴다 */
    loadError: hasError
      ? {
          message: getErrorMessage(query.error),
          retry: () => void query.refetch(),
          isRetrying: query.isFetching,
        }
      : null,
    toast,
    toggle,
    toggleAll,
    toggleExpand,
    toggleDeleteMode,
    handleMoveToFridge,
    handleDelete,
    handleMoveRecipe,
  };
}
