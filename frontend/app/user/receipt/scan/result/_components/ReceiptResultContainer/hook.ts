import { useState } from "react";
import { useRouter } from "next/navigation";

import { pushForward, replaceBack } from "@/lib/nav-transition";

import {
  applyScanInfoEdit,
  needsQuantityConfirmation,
  SCAN_ITEM_NEW_PATH,
  SCAN_PATH,
  type ScanInfoEdit,
  type ScanResult,
  toReceiptPayload,
} from "../../../_lib/scan";

type InfoSheet = "store" | "purchase";

export type ReceiptResultContainerOptions = {
  /** OCR 결과(API 20). 없으면 분석 중(최대 30초). 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  result?: ScanResult;
  isSubmitting?: boolean;
  /** 매장명·구매일을 고쳤을 때(등록 전 상태에 반영). 없으면(미리보기) 이 화면 안에서만 바꾼다 */
  onEditInfo?: (info: ScanInfoEdit) => void;
  /** 처음부터 열어 둘 수정 시트. 미리보기용 */
  initialSheet?: InfoSheet | null;
};

/** p3.3 OCR 결과 화면의 수정 시트·미리보기 편집·수량 안내·이동 */
export function useReceiptResultContainer({
  result,
  isSubmitting = false,
  onEditInfo,
  initialSheet = null,
}: ReceiptResultContainerOptions) {
  const router = useRouter();
  const [infoSheet, setInfoSheet] = useState<InfoSheet | null>(initialSheet);
  // 미리보기는 고친 값을 이 화면 안에서만 들고 있는다. 실제 화면은 onEditInfo로 등록 전 상태(ReceiptScanProvider)를 고친다
  const [localResult, setLocalResult] = useState<ScanResult | undefined>(undefined);
  const shownResult = onEditInfo ? result : (localResult ?? result);
  const editInfo = (info: ScanInfoEdit) => {
    setInfoSheet(null);
    if (onEditInfo) onEditInfo(info);
    else if (shownResult) setLocalResult(applyScanInfoEdit(shownResult, info));
  };
  const itemCount = shownResult?.items.length ?? 0;
  const unconfirmed = shownResult?.items.filter(needsQuantityConfirmation) ?? [];
  const quantityNotice =
    unconfirmed.length === 1
      ? `${unconfirmed[0].name}의 수량 확인이 필요해요. 재료를 눌러 수량을 수정해 주세요.`
      : unconfirmed.length > 1
        ? `수량 확인이 필요한 식재료가 ${unconfirmed.length}개 있어요. 재료를 눌러 수량을 수정해 주세요.`
        : null;

  return {
    shownResult,
    itemCount,
    quantityNotice,
    /** 수량 미확정·필수 영수증 정보 누락 시 등록을 막는다. */
    canRegister: Boolean(shownResult && toReceiptPayload(shownResult)),
    infoSheet,
    openStoreSheet: () => setInfoSheet("store"),
    openPurchaseSheet: () => setInfoSheet("purchase"),
    closeInfoSheet: () => setInfoSheet(null),
    editInfo,
    goBack: () => {
      if (!isSubmitting) replaceBack(router, "/user/receipt/receipts");
    },
    goAddItem: () => pushForward(router, SCAN_ITEM_NEW_PATH),
    // TODO(#543): 재촬영은 지금 OCR 결과를 버린다(receipt_result_abandoned). 확인 모달을 띄울지는 #250에서 정하고 #543에서 만든다
    goRescan: () => replaceBack(router, SCAN_PATH),
  };
}
