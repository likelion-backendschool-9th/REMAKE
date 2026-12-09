"use client";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";

import { ReceiptResultContainer } from "../ReceiptResultContainer/ReceiptResultContainer";
import { ReceiptScanFailure } from "../ReceiptScanFailure/ReceiptScanFailure";
import { useReceiptScanResultContainer } from "./hook";

import styles from "./receiptScanResultContainer.module.css";

/** 실제 경로의 OCR 요청·로딩·실패 연결. 마크업 미리보기는 기존 ReceiptResultContainer를 쓴다. */
export function ReceiptScanResultContainer() {
  const {
    loading,
    hasCapture,
    scan,
    result,
    register,
    editInfo,
    isSubmitting,
    backToList,
    retake,
    galleryAction,
  } = useReceiptScanResultContainer();

  if (loading) return <ReceiptResultContainer />;

  if (hasCapture && result)
    return (
      <ReceiptResultContainer
        result={result}
        onRegister={register}
        onEditInfo={editInfo}
        isSubmitting={isSubmitting}
      />
    );

  const retakeAction = { label: "영수증 다시 찍기", onClick: retake };

  // 피그마 p3.3-요청 실패: 실패 이유(code)마다 문구가 다르다
  if (hasCapture && scan.status === "error")
    return (
      <ReceiptScanFailure
        error={scan.error}
        action={retakeAction}
        galleryAction={galleryAction}
        onBack={backToList}
      />
    );

  return (
    <>
      <SubHeader title="영수증" onBack={backToList} />
      <main className={styles.main}>
        {!hasCapture && (
          <ResultState
            variant="info"
            title="영수증 사진을 선택해 주세요"
            description="사진을 찍거나 앨범에서 골라 주세요."
            action={<Button onClick={retakeAction.onClick}>{retakeAction.label}</Button>}
          />
        )}
      </main>
    </>
  );
}
