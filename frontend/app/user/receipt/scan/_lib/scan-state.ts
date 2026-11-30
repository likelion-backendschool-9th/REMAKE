"use client";

import { createContext, useContext } from "react";

import type { ReceiptCapture } from "./capture";
import type { ReceiptScanResponse } from "./queries";

export type ReceiptScanState =
  | { status: "idle" | "pending"; data?: never; error?: never }
  | { status: "success"; data: ReceiptScanResponse; error?: never }
  | { status: "error"; data?: never; error: Error };

export const ReceiptScanContext = createContext<{
  scan: ReceiptScanState;
  startScan: (capture: ReceiptCapture) => void;
} | null>(null);

/** #101은 scan.data의 원본 응답을 결과·편집 화면에 연결한다. */
export function useReceiptScan() {
  const context = useContext(ReceiptScanContext);
  if (!context) throw new Error("ReceiptScanProvider is required");
  return context;
}
