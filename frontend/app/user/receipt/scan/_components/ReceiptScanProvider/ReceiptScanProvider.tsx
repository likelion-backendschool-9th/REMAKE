"use client";

import type { ReactNode } from "react";

import { Toast } from "@/components/Toast/Toast";

import { ReceiptScanContext } from "../../_lib/scan-state";
import { useReceiptScanProvider } from "./hook";

import styles from "./receiptScanProvider.module.css";

/** 결과·편집 사이의 상태와 #497의 측정 시작 시각을 메모리에만 유지한다(useReceiptScanProvider). */
export function ReceiptScanProvider({ children }: { children: ReactNode }) {
  const { value, toast } = useReceiptScanProvider();

  return (
    <ReceiptScanContext value={value}>
      {children}
      <div className={styles.toast} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </ReceiptScanContext>
  );
}
