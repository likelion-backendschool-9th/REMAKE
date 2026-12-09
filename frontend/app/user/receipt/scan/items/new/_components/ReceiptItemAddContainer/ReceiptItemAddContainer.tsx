"use client";

import { useContext, useState } from "react";
import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import {
  IngredientForm,
  IngredientFormSkeleton,
  type IngredientSheet,
} from "@/components/IngredientForm/IngredientForm";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { EMPTY_DRAFT, type IngredientDraft, isDraftComplete } from "@/lib/ingredient-form";
import { replaceBack } from "@/lib/nav-transition";
import { useIngredientImageResolver, useIngredientUnitResolver } from "@/lib/queries/ingredients";

import { draftToScanItem, RECEIPT_TEXT_SHEET_COPY, SCAN_RESULT_PATH } from "../../../../_lib/scan";
import { ReceiptScanContext } from "../../../../_lib/scan-state";

import styles from "./ReceiptItemAddContainer.module.css";

type ReceiptItemAddContainerProps = {
  /** 불러오는 중(OCR 결과 화면 상태를 아직 못 읽음). 미리보기용 */
  isLoading?: boolean;
  live?: boolean;
  /** 처음 값. 미리보기용, 기본 빈 값(피그마 p3.3.2-재료 추가) */
  initialDraft?: IngredientDraft;
  /** 처음부터 열어 둘 값 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
};

/**
 * p3.3.2 영수증 재료 추가. 냉장고 재료 추가(p2.2)와 같은 화면. 가격을 뺀 값을 모두 채우면 "재료 추가"가 켜진다.
 * 추가한 품목은 서버로 보내지 않고 OCR 결과 화면 상태에 더한다. 등록(API 21) 때 한꺼번에 보낸다(domain-rules 3).
 * 상태: 불러오는 중(p3.3.2-재료 추가-스켈레톤) / 빈 값 / 값 시트(재료명·카테고리·보관 위치·소비 기한·가격·수량).
 * 수량 행을 누르면 수량만 고치는 시트가 열린다. 단위는 재료명이 정한 값을 유지하고, 단위가 없으면 행이 꺼진다.
 */
export function ReceiptItemAddContainer({
  isLoading = false,
  live = false,
  initialDraft = EMPTY_DRAFT,
  initialSheet = null,
}: ReceiptItemAddContainerProps) {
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

  return (
    <>
      <SubHeader title="재료 추가" />
      <main className={styles.main} aria-busy={isLoading || undefined}>
        {isLoading ? (
          <IngredientFormSkeleton />
        ) : (
          <IngredientForm
            draft={draft}
            onChange={setDraft}
            resolveUnit={live ? resolveUnit : undefined}
            onUnitError={context?.showError}
            textSheetCopy={RECEIPT_TEXT_SHEET_COPY}
            initialSheet={initialSheet}
            receiptAmountSheet
            unitChoice
          />
        )}
      </main>
      <BottomBar>
        <Button disabled={isLoading || isSaving || !isDraftComplete(draft)} onClick={handleSubmit}>
          재료 추가
        </Button>
      </BottomBar>
    </>
  );
}
