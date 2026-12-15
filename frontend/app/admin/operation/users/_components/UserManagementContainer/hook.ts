import { useRef, useState } from "react";

import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";

import { useUserListQueryState } from "../../_hooks/useUserListQueryState";
import type { AdminUser, QuotaAdjustment, UserFilter } from "../../_lib/users";

type ToastMessage = { text: string; variant: "success" | "error" };

export type UserManagementContainerOptions = {
  users?: AdminUser[];
  /** 서버가 필터·검색을 적용한 목록이면 true. 화면에서 한 번 더 거르지 않는다 */
  isServerFiltered?: boolean;
  /** 선택한 회원 번호. 없으면 컨테이너가 고른다(미리보기) */
  selectedId?: number;
  onSelectUser?: (userId: number) => void;
  /** 생성 횟수 조정 요청. 실패하면 throw한다. 없으면 미리보기처럼 화면 값만 바꾼다 */
  onAdjust?: (userId: number, adjustment: QuotaAdjustment) => Promise<unknown>;
  initialSelectedId?: number;
  initialFilter?: UserFilter;
  initialSearch?: string;
  initialModal?: "adjust" | "reason-empty";
  initialToast?: string;
};

/** 필터·검색(주소), 고른 회원, 생성 횟수 조정 창과 조정 요청·결과 토스트 */
export function useUserManagementContainer({
  users,
  isServerFiltered = false,
  selectedId: selectedIdProp,
  onSelectUser,
  onAdjust,
  initialSelectedId,
  initialFilter = "ALL",
  initialSearch = "",
  initialModal,
  initialToast,
}: UserManagementContainerOptions) {
  const { filter, userId, setFilter, setUserId } = useUserListQueryState({
    filter: initialFilter,
    search: initialSearch,
  });
  const [internalSelectedId, setInternalSelectedId] = useState(initialSelectedId);
  const [isModalOpen, setIsModalOpen] = useState(Boolean(initialModal));
  const [rewardOverrides, setRewardOverrides] = useState<Record<number, number>>({});
  const toast = useTimedToast<ToastMessage>(
    initialToast ? { text: initialToast, variant: "success" } : null,
  );
  const adjustingRef = useRef(false);
  const selectedId = selectedIdProp ?? internalSelectedId;
  const searchedId = userId.trim().replace(/^#/, "");
  const visibleUsers = isServerFiltered
    ? users
    : users?.filter(
        (user) =>
          (filter === "ALL" || (Boolean(user.currentSanction) && !user.deletedAt)) &&
          (!userId.trim() || String(user.userId) === searchedId),
      );
  const selected = visibleUsers?.find((user) => user.userId === selectedId) ?? visibleUsers?.[0];
  const quota = selected?.quota;
  const canAdjust = Boolean(selected && !selected.deletedAt && quota && !quota.blocked);
  const remaining = selected
    ? (rewardOverrides[selected.userId] ?? quota?.rewardRemaining ?? 0)
    : 0;

  const selectUser = (id: number) => {
    setInternalSelectedId(id);
    onSelectUser?.(id);
    setIsModalOpen(false);
  };

  const handleConfirm = async (adjustment: QuotaAdjustment) => {
    if (!selected) return;
    const { delta } = adjustment;
    const text = `생성 횟수를 ${Math.abs(delta)}회 ${delta > 0 ? "늘렸어요" : "줄였어요"}`;

    if (!onAdjust) {
      // 미리보기에서만 표시 값을 바꾼다
      setRewardOverrides((values) => ({ ...values, [selected.userId]: remaining + delta }));
      setIsModalOpen(false);
      toast.show({ text, variant: "success" });
      return;
    }

    // 같은 제출이 두 번 들어와도 한 번만 보낸다
    if (adjustingRef.current) return;
    adjustingRef.current = true;
    setIsModalOpen(false);
    try {
      await onAdjust(selected.userId, adjustment);
      toast.show({ text, variant: "success" });
    } catch (error) {
      toast.show({ text: getErrorMessage(error), variant: "error" });
    } finally {
      adjustingRef.current = false;
    }
  };

  return {
    filter,
    userId,
    setFilter,
    setUserId,
    /** 검색어에서 앞의 #을 뗀 회원 번호 */
    searchedId,
    visibleUsers,
    selected,
    quota,
    canAdjust,
    remaining,
    selectUser,
    isModalOpen,
    openModal: () => setIsModalOpen(true),
    closeModal: () => setIsModalOpen(false),
    handleConfirm,
    toast,
  };
}
