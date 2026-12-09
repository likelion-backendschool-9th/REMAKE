"use client";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import {
  IngredientForm,
  IngredientFormSkeleton,
  type IngredientSheet,
} from "@/components/IngredientForm/IngredientForm";
import { SubHeader } from "@/components/SubHeader/SubHeader";

import { RECEIPT_TEXT_SHEET_COPY } from "../../../../_lib/scan";
import { type ReceiptItemAddOptions, useReceiptItemAddContainer } from "./hook";

import styles from "./receiptItemAddContainer.module.css";

type ReceiptItemAddContainerProps = ReceiptItemAddOptions & {
  /** 불러오는 중(OCR 결과 화면 상태를 아직 못 읽음). 미리보기용 */
  isLoading?: boolean;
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
  initialSheet = null,
  ...options
}: ReceiptItemAddContainerProps) {
  const { draft, setDraft, canSubmit, handleSubmit, resolveUnit, showError } =
    useReceiptItemAddContainer(options);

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
            resolveUnit={resolveUnit}
            onUnitError={showError}
            textSheetCopy={RECEIPT_TEXT_SHEET_COPY}
            initialSheet={initialSheet}
            receiptAmountSheet
            unitChoice
          />
        )}
      </main>
      <BottomBar>
        <Button disabled={isLoading || !canSubmit} onClick={handleSubmit}>
          재료 추가
        </Button>
      </BottomBar>
    </>
  );
}
