"use client";

import { createContext, useContext } from "react";

import type { ReceiptCapture } from "./capture";
import type { ReceiptScanResponse } from "./queries";
import type { ScanInfoEdit, ScanItem, ScanResult, toReceiptPayload } from "./scan";

export type ReceiptScanState =
  | { status: "idle" | "pending"; data?: never; error?: never }
  | { status: "success"; data: ReceiptScanResponse; error?: never }
  | { status: "error"; data?: never; error: Error };

export const ReceiptScanContext = createContext<{
  scan: ReceiptScanState;
  result: ScanResult | null;
  /** #102: 원본 사진·확정 payload·정확도 카운트를 한 번에 읽는다. */
  registration: {
    image: File;
    payload: NonNullable<ReturnType<typeof toReceiptPayload>>;
    ocrItemCount: number;
    editedItemCount: number;
    deletedItemCount: number;
    addedItemCount: number;
  } | null;
  isSubmitting: boolean;
  register: () => void;
  editItem: (index: number, item: ScanItem) => void;
  deleteItem: (index: number) => void;
  addItem: (item: ScanItem) => void;
  /** 매장명 또는 구매일을 고친다(p3.3 매장명·구매일 수정 시트, #321) */
  editInfo: (info: ScanInfoEdit) => void;
  showError: (error: unknown) => void;
  startScan: (capture: ReceiptCapture) => void;
  markResultEditable: () => void;
} | null>(null);

/** 등록 전의 OCR 응답과 편집 상태. 영속 저장하지 않는다. */
export function useReceiptScan() {
  const context = useContext(ReceiptScanContext);
  if (!context) throw new Error("ReceiptScanProvider is required");
  return context;
}
