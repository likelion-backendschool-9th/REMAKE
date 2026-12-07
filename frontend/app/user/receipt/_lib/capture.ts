"use client";

import { createContext, useContext } from "react";

export type ScanMethod = "camera" | "upload";
export type ReceiptCapture = { image: File; scanMethod: ScanMethod };

type ReceiptCaptureContextValue = {
  capture: ReceiptCapture | null;
  preparingPhoto: ScanMethod | null;
  openCamera: () => void;
  openUpload: () => void;
  clearCapture: () => void;
};

// 목록과 scan은 형제 라우트이므로 공통 부모 receipt에서 파일 입력과 상태를 공유한다.
export const ReceiptCaptureContext = createContext<ReceiptCaptureContextValue | null>(null);

export function useReceiptCapture() {
  const context = useContext(ReceiptCaptureContext);
  if (!context) throw new Error("ReceiptCaptureProvider is required");
  return context;
}
