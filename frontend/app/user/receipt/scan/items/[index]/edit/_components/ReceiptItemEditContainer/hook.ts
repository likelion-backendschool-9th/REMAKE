import { useContext, useState } from "react";
import { useRouter } from "next/navigation";

import { useIngredientImageResolver, useIngredientUnitResolver } from "@/hooks/ingredients";
import {
  type IngredientDraft,
  isDraftChanged,
  isDraftComplete,
  toDraft,
} from "@/lib/ingredient-form";
import { replaceBack } from "@/lib/nav-transition";

import {
  draftToScanItem,
  SCAN_RESULT_PATH,
  type ScanItem,
  scanItemToDetail,
} from "../../../../../_lib/scan";
import { ReceiptScanContext } from "../../../../../_lib/scan-state";

export type ReceiptItemEditOptions = {
  /** 고칠 OCR 품목(화면 상태) */
  item: ScanItem;
  /** 품목 순서(주소의 [index]) */
  index: number;
  /** 실제 경로. 꺼져 있으면(미리보기) 등록 전 상태를 바꾸지 않는다 */
  live?: boolean;
  /** 처음 입력 값. 미리보기용, 기본은 OCR 값 그대로 */
  initialDraft?: IngredientDraft;
  /** 처음부터 삭제 확인 모달을 연다. 미리보기용 */
  initialDeleteOpen?: boolean;
};

/** 고칠 품목 입력값·"재료 수정"·삭제 모달. 서버로 보내지 않고 OCR 결과 화면 상태만 바꾼다(domain-rules 3) */
export function useReceiptItemEditBody({
  item,
  index,
  live = false,
  initialDraft,
  initialDeleteOpen = false,
}: ReceiptItemEditOptions) {
  const router = useRouter();
  const context = useContext(ReceiptScanContext);
  const resolveUnit = useIngredientUnitResolver();
  const resolveImage = useIngredientImageResolver();
  const detail = scanItemToDetail(item, index);
  const [draft, setDraft] = useState(() => initialDraft ?? toDraft(detail));
  const [isDeleteOpen, setIsDeleteOpen] = useState(initialDeleteOpen);
  const [isSaving, setIsSaving] = useState(false);

  const canSubmit = isDraftComplete(draft) && isDraftChanged(draft, detail) && !isSaving;

  const handleSubmit = async () => {
    const next = draftToScanItem(draft);
    if (!next) return;
    if (live) {
      // 이름을 바꾸면 새 이름의 사전 그림을 받아 둔다(API 14, 단위와 같은 캐시). 없으면 카테고리 그림
      setIsSaving(true);
      const imageUrl =
        next.name === item.name ? item.imageUrl : await resolveImage(next.name, next.categoryCode);
      context?.editItem(index, { ...next, imageUrl });
    }
    replaceBack(router, SCAN_RESULT_PATH);
  };

  const handleDelete = () => {
    // 다른 화면으로 가기 전에 먼저 닫는다(blueprint §7.1)
    setIsDeleteOpen(false);
    if (live) context?.deleteItem(index);
    replaceBack(router, SCAN_RESULT_PATH);
  };

  return {
    detail,
    draft,
    setDraft,
    canSubmit,
    handleSubmit,
    isDeleteOpen,
    openDelete: () => setIsDeleteOpen(true),
    closeDelete: () => setIsDeleteOpen(false),
    handleDelete,
    resolveUnit: live ? resolveUnit : undefined,
    showError: context?.showError,
  };
}
