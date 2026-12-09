"use client";

import { ApiError } from "@/lib/api/errors";

import { ReceiptScanFailure } from "../../../user/receipt/scan/result/_components/ReceiptScanFailure/ReceiptScanFailure";

/**
 * OCR 실패 화면 미리보기. 미리보기 페이지는 서버 컴포넌트라 오류 객체·누를 때 함수를 바로 넘길 수 없어
 * code(문자열)만 받아 여기서 만든다. code가 없으면 피그마 기본 문구
 */
export function ScanFailurePreview({ code }: { code?: string }) {
  return (
    <ReceiptScanFailure
      error={code ? new ApiError({ code, status: null }) : null}
      action={{ label: "영수증 다시 찍기", onClick: () => {} }}
      galleryAction={{ onClick: () => {} }}
      onBack={() => {}}
    />
  );
}
