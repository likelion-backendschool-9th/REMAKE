"use client";

import { FailurePage } from "@/components/FailurePage/FailurePage";

import { getScanFailureCopy } from "../../_lib/scan-failure";

type ReceiptScanFailureProps = {
  /** 분석 요청(API 20)이 던진 오류. code마다 문구가 다르다(_lib/scan-failure.ts) */
  error: unknown;
  /** 아래 버튼: 보통 "영수증 다시 찍기", 테스트 중에는 "영수증 목록으로"(#480) */
  action: { label: string; onClick: () => void };
  /** 아래 버튼 위 "갤러리에서 고르기". 테스트 중에는 앨범을 열지 않으므로 넘기지 않는다 */
  galleryAction?: { onClick: () => void; disabled?: boolean };
  onBack: () => void;
};

/** 피그마 p3.3-요청 실패(6543:8890). OCR 결과 화면(/user/receipt/scan/result)의 실패 상태 */
export function ReceiptScanFailure({
  error,
  action,
  galleryAction,
  onBack,
}: ReceiptScanFailureProps) {
  const copy = getScanFailureCopy(error);
  return (
    <FailurePage
      headline="Failed"
      image={{ src: "/images/receipt/ocr-failed.webp", size: 263 }}
      title={copy.title}
      description={copy.description}
      action={action}
      secondaryAction={galleryAction && { label: "갤러리에서 고르기", ...galleryAction }}
      onBack={onBack}
    />
  );
}
