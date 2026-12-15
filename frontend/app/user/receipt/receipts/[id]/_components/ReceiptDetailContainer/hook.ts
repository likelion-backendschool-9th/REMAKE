import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { type QueryClient, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { isApiError } from "@/api/client";
import { expenseKeys } from "@/api/expenses";
import { receiptKeys } from "@/api/receipts";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage, getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { replaceBack } from "@/lib/nav-transition";

import { type ReceiptDetail, toReceiptDetail } from "../../../_lib/receipts";
import { deleteReceipt, fetchReceipt } from "./api";

const RECEIPTS_PATH = "/user/receipt/receipts";

/** 영수증 하나(API 23) */
function useReceiptQuery(id: number, options: { enabled: boolean }) {
  return useQuery({
    queryKey: receiptKeys.detail(id),
    queryFn: () => fetchReceipt(id),
    enabled: options.enabled,
  });
}

/**
 * 영수증 목록(모든 달)과 소비 패턴을 다시 받게 한다. 영수증을 지우면 식비와 소비 패턴에서도 빠진다.
 * 지운 영수증의 상세는 건드리지 않는다(보고 있는 화면이 404로 바뀌지 않게). 냉장고 재료 캐시도 건드리지 않는다
 */
function invalidateReceiptLists(queryClient: QueryClient) {
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: receiptKeys.lists() }),
    queryClient.invalidateQueries({ queryKey: expenseKeys.all }),
  ]);
}

/** 영수증 삭제(API 24) */
function useDeleteReceiptMutation(id: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => deleteReceipt(id),
    onSuccess: () => invalidateReceiptLists(queryClient),
  });
}

export type ReceiptDetailContainerOptions = {
  /** 실제 화면(/user/receipt/receipts/[id])에서 켠다. 켜면 영수증(API 23)을 서버에서 불러와 삭제(API 24)를 서버로 하고, 꺼 두면 아래 값(미리보기)만 쓴다 */
  live?: boolean;
  /** 주소의 영수증 id(live). 양의 정수가 아니면 null이고 "영수증을 찾을 수 없어요"를 보인다 */
  receiptId?: number | null;
  /** 영수증 상세(API 23). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  receipt?: ReceiptDetail;
  /** 삭제 확인 모달을 처음부터 연다. 미리보기용 */
  initialDeleteOpen?: boolean;
};

/**
 * 영수증 상세의 값과 동작: 조회(API 23, 값이 오면 E36 한 번), 삭제 확인 모달과 삭제(API 24, 성공하면 E37 후 목록으로).
 * 이미 지워진 영수증(404)을 지우려 하면 목록을 새로 받고 목록으로 보낸다
 */
export function useReceiptDetailContainer({
  live = false,
  receiptId = null,
  receipt: previewReceipt,
  initialDeleteOpen = false,
}: ReceiptDetailContainerOptions) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [isDeleteOpen, setIsDeleteOpen] = useState(initialDeleteOpen);
  const toast = useTimedToast<string>();
  const query = useReceiptQuery(receiptId ?? 0, { enabled: live && receiptId !== null });
  const deleteMutation = useDeleteReceiptMutation(receiptId ?? 0);
  const receipt =
    live && query.data ? toReceiptDetail(query.data) : live ? undefined : previewReceipt;

  // E36: 영수증 상세가 열릴 때, 값이 오면 한 번
  const hasTracked = useRef(false);
  useEffect(() => {
    if (!live || !query.data || hasTracked.current) return;
    hasTracked.current = true;
    track("receipt_detail_viewed");
  }, [live, query.data]);

  const goToList = () => replaceBack(router, RECEIPTS_PATH);

  const confirmDelete = () => {
    // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
    setIsDeleteOpen(false);
    if (!live) {
      goToList();
      return;
    }
    deleteMutation.mutate(undefined, {
      onSuccess: () => {
        // E37: 삭제 모달에서 삭제했을 때. 뒤로 가도 지운 영수증 상세로 돌아가지 않게 replace
        track("receipt_deleted");
        goToList();
      },
      onError: (error) => {
        // 이미 지워진 영수증(다른 기기 등)이면 목록을 새로 받고 목록으로 보낸다
        if (isApiError(error) && error.status === 404) {
          void invalidateReceiptLists(queryClient);
          goToList();
          return;
        }
        trackErrorShown(error);
        toast.show(getErrorMessage(error));
      },
    });
  };

  const isLoadFailed = live && (receiptId === null || (query.isError && !query.data));
  const isNotFound = receiptId === null || (isApiError(query.error) && query.error.status === 404);

  return {
    receipt,
    /** 영수증을 받지 못함(주소 id가 틀림 포함). 없으면 null. 없는 영수증이면 다시 시도를 두지 않는다 */
    loadError: isLoadFailed
      ? {
          isNotFound,
          message: isNotFound
            ? getErrorMessageByCode("RECEIPT_NOT_FOUND")
            : getErrorMessage(query.error),
          retry: () => void query.refetch(),
        }
      : null,
    goToList,
    isDeleteOpen,
    openDelete: () => setIsDeleteOpen(true),
    closeDelete: () => setIsDeleteOpen(false),
    confirmDelete,
    isDeleting: deleteMutation.isPending,
    toast,
  };
}
