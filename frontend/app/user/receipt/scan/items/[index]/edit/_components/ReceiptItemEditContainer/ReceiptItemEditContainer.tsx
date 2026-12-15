"use client";

import { TrashBinTrashIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { IconButton } from "@/components/IconButton/IconButton";
import {
  IngredientForm,
  IngredientFormSkeleton,
  type IngredientSheet,
} from "@/components/IngredientForm/IngredientForm";
import { IngredientRow } from "@/components/IngredientRow/IngredientRow";
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { describeIngredient } from "@/lib/ingredient-form";
import { getIngredientImage } from "@/lib/ingredients";

import { RECEIPT_TEXT_SHEET_COPY, type ScanItem } from "../../../../../_lib/scan";
import { type ReceiptItemEditOptions, useReceiptItemEditBody } from "./hook";

import styles from "./receiptItemEditContainer.module.css";

type ReceiptItemEditBodyProps = ReceiptItemEditOptions & {
  /** 처음부터 열어 둘 값 시트. 미리보기용 */
  initialSheet?: IngredientSheet | null;
};

type ReceiptItemEditContainerProps = Omit<ReceiptItemEditBodyProps, "item" | "index"> & {
  /** 고칠 OCR 품목(화면 상태). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  item?: ScanItem;
  /** 품목 순서(주소의 [index]) */
  index?: number;
};

/**
 * p3.3.1 영수증 재료 수정. 냉장고 재료 수정(p2.1)과 같은 화면: 위에 OCR 값 요약, 아래 입력 카드, 오른쪽 위 휴지통.
 * 고친 값은 서버로 보내지 않고 OCR 결과 화면 상태만 바꾼다. 등록(API 21) 때 한꺼번에 보낸다(domain-rules 3).
 * 상태: 불러오는 중(p3.3.1-재료 수정-스켈레톤) / 기본 / 값 시트(재료명·카테고리·보관 위치·소비 기한·가격·수량) / 삭제 모달.
 * 수량이 없으면 행에 빨간 "측정 불가"를 보이고, 행을 누르면 수량만 고치는 시트가 열린다. 단위는 서버 값을 유지하고,
 * 사전에 없어 기본값 개로 정한 품목(unitSource=DEFAULT)만 시트의 단위 칩으로 고른다(#642, 등록 API 21이 고른 단위로 저장).
 */
export function ReceiptItemEditContainer({
  item,
  index = 0,
  ...rest
}: ReceiptItemEditContainerProps) {
  if (!item) return <ReceiptItemEditLoading />;
  return <ReceiptItemEditBody key={index} item={item} index={index} {...rest} />;
}

/** 피그마 p3.3.1-재료 수정-스켈레톤: 요약 줄 자리(그림 칸 50 + 글) + 값 자리만 회색인 카드 */
function ReceiptItemEditLoading() {
  return (
    <>
      <SubHeader title="재료 수정" />
      <main className={styles.main} aria-busy="true">
        <div className={styles.loadingRow}>
          <Skeleton width="3.125rem" height="3.125rem" radius="var(--radius-xs)" />
          <Skeleton width="10rem" height="2.25rem" />
        </div>
        <div className={styles.form}>
          <IngredientFormSkeleton info="edit" />
        </div>
      </main>
      <BottomBar>
        <Button disabled>재료 수정</Button>
      </BottomBar>
    </>
  );
}

function ReceiptItemEditBody({ initialSheet = null, ...options }: ReceiptItemEditBodyProps) {
  const { item } = options;
  const {
    detail,
    draft,
    setDraft,
    canSubmit,
    handleSubmit,
    isDeleteOpen,
    openDelete,
    closeDelete,
    handleDelete,
    resolveUnit,
    showError,
  } = useReceiptItemEditBody(options);

  return (
    <>
      <SubHeader
        title="재료 수정"
        right={
          <IconButton
            icon={<TrashBinTrashIcon strokeWidth={1.8} />}
            iconSize={20}
            label="재료 삭제"
            onClick={openDelete}
          />
        }
      />
      <main className={styles.main}>
        <IngredientRow
          name={item.name}
          imageSrc={getIngredientImage(item.categoryCode, item.imageUrl)}
          imageFrame="square"
          description={describeIngredient(detail)}
          className={styles.summary}
        />
        <div className={styles.form}>
          <IngredientForm
            draft={draft}
            onChange={setDraft}
            resetAmountOnUnitChange={options.live ?? false}
            resolveUnit={resolveUnit}
            onUnitError={showError}
            textSheetCopy={RECEIPT_TEXT_SHEET_COPY}
            initialSheet={initialSheet}
            receiptAmountSheet
            unitChoice
            info="edit"
            unmeasuredAmount
          />
        </div>
      </main>
      <BottomBar>
        <Button disabled={!canSubmit} onClick={handleSubmit}>
          재료 수정
        </Button>
      </BottomBar>

      {/* 피그마 p3.3.1-재료 수정-삭제 모달 */}
      <ConfirmModal
        isOpen={isDeleteOpen}
        onClose={closeDelete}
        onConfirm={handleDelete}
        title="재료를 삭제할까요?"
        message="해당 재료를 삭제하시더라도 재료를 직접 추가하실 수 있어요. 재료를 삭제하시겠어요?"
        cancelLabel="취소"
        confirmLabel="삭제하기"
        tone="danger"
      />
    </>
  );
}
