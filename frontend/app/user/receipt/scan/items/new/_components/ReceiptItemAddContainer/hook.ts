import { useContext, useState } from "react";
import { useRouter } from "next/navigation";

import { useIngredientImageResolver, useIngredientUnitResolver } from "@/hooks/ingredients";
import { EMPTY_DRAFT, type IngredientDraft, isDraftComplete } from "@/lib/ingredient-form";
import { replaceBack } from "@/lib/nav-transition";

import { draftToScanItem, SCAN_RESULT_PATH } from "../../../../_lib/scan";
import { ReceiptScanContext } from "../../../../_lib/scan-state";

export type ReceiptItemAddOptions = {
  /** 실제 경로. 꺼져 있으면(미리보기) 등록 전 상태를 바꾸지 않는다 */
  live?: boolean;
  /** 처음 값. 미리보기용, 기본 빈 값(피그마 p3.3.2-재료 추가) */
  initialDraft?: IngredientDraft;
};

/** 추가할 품목 입력값과 "재료 추가". 서버로 보내지 않고 OCR 결과 화면 상태에 더한다(domain-rules 3) */
export function useReceiptItemAddContainer({
  live = false,
  initialDraft = EMPTY_DRAFT,
}: ReceiptItemAddOptions) {
  const router = useRouter();
  const context = useContext(ReceiptScanContext);
  const resolveUnit = useIngredientUnitResolver();
  const resolveImage = useIngredientImageResolver();
  const [draft, setDraft] = useState(initialDraft);
  const [isSaving, setIsSaving] = useState(false);

  const handleSubmit = async () => {
    const item = draftToScanItem(draft);
    if (!item) return;
    if (live) {
      // 그림을 받는 동안 다시 눌러 같은 품목이 두 번 더해지지 않게 버튼을 끈다
      setIsSaving(true);
      // 재료명이 사전과 정확히 같으면 그 재료 그림(API 14, 단위와 같은 캐시). 없으면 카테고리 그림
      const imageUrl = await resolveImage(item.name, item.categoryCode);
      context?.addItem({ ...item, imageUrl });
    }
    replaceBack(router, SCAN_RESULT_PATH);
  };

  return {
    draft,
    setDraft,
    canSubmit: !isSaving && isDraftComplete(draft),
    handleSubmit,
    resolveUnit: live ? resolveUnit : undefined,
    showError: context?.showError,
  };
}
