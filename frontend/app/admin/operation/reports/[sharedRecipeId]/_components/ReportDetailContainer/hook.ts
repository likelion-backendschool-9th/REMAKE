import { useRef, useState } from "react";

import { isApiError } from "@/api/errors";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";

import type { ReportAction } from "../../../_lib/reports";

type ToastMessage = { variant: "success" | "error"; message: string };

/** 처리 뒤 토스트 문구(a4.1). 처리 완료는 성공, 이미 처리됨은 오류 토스트로 보인다 */
const RESULT_TOAST: Record<ReportAction, ToastMessage> = {
  VIOLATION: { variant: "success", message: "위반으로 처리했어요" },
  NO_ISSUE: { variant: "success", message: "문제 없음으로 처리했어요" },
  DELETED: { variant: "success", message: "글을 삭제했어요" },
};

const ALREADY_HANDLED_TOAST: ToastMessage = {
  variant: "error",
  message: "다른 운영자가 이미 처리한 신고예요. 목록을 새로 불러올게요",
};

export type ReportDetailContainerOptions = {
  /** 미리보기에서 확인창을 바로 열 때 쓴다(a4.1 위반 확인·문제 없음 확인·글 삭제 확인) */
  initialAction?: ReportAction;
  /** 미리보기에서 토스트를 바로 띄울 때 쓴다(처리 완료 / 이미 처리됨) */
  initialToast?: "handled" | "alreadyHandled";
  /** 확인창에서 고른 처리를 보낸다(API 67). 실패하면 던진다. 없으면(미리보기) 토스트만 띄운다 */
  onAction?: (action: ReportAction) => Promise<unknown>;
  /** 처리 요청 중이면 처리 버튼과 확인창을 막는다(중복 클릭 방지) */
  isActionPending?: boolean;
};

/** 처리 확인창(고른 처리)과 처리 요청·결과 토스트 */
export function useReportDetailContainer({
  initialAction,
  initialToast,
  onAction,
  isActionPending = false,
}: ReportDetailContainerOptions) {
  const [action, setAction] = useState<ReportAction | null>(initialAction ?? null);
  // 같은 틱의 연속 클릭은 다시 그려지기 전이라 상태로 막지 못하므로, 보내는 중인지를 ref로도 본다
  const submittingRef = useRef(false);
  const toast = useTimedToast<ToastMessage>(
    initialToast === "handled"
      ? RESULT_TOAST.VIOLATION
      : initialToast === "alreadyHandled"
        ? ALREADY_HANDLED_TOAST
        : null,
  );

  const handleConfirm = async () => {
    if (!action || isActionPending || submittingRef.current) return;
    if (!onAction) {
      setAction(null);
      toast.show(RESULT_TOAST[action]);
      return;
    }
    submittingRef.current = true;
    try {
      await onAction(action);
      setAction(null);
      toast.show(RESULT_TOAST[action]);
    } catch (error) {
      setAction(null);
      toast.show(
        isApiError(error) && error.code === "REPORT_ALREADY_HANDLED"
          ? ALREADY_HANDLED_TOAST
          : { variant: "error", message: getErrorMessage(error) },
      );
    } finally {
      submittingRef.current = false;
    }
  };

  return {
    action,
    chooseAction: (next: ReportAction) => setAction(next),
    closeConfirm: () => setAction(null),
    confirm: () => void handleConfirm(),
    isActionPending,
    toast,
  };
}
