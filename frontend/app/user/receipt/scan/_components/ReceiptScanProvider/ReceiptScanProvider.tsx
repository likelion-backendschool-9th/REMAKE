"use client";

import { type ReactNode, useCallback, useEffect, useRef } from "react";

import { type ReceiptCapture, useScanCapture } from "../../_lib/capture";
import { useReceiptScanMutation } from "../../_lib/queries";
import { ReceiptScanContext, type ReceiptScanState } from "../../_lib/scan-state";

/** 결과·편집 페이지 사이에서 뮤테이션을 유지한다. 응답은 별도 저장소에 복사하지 않는다. */
export function ReceiptScanProvider({ children }: { children: ReactNode }) {
  const { capture } = useScanCapture();
  const mutation = useReceiptScanMutation();
  const { mutate, reset } = mutation;
  const startedCaptureRef = useRef<ReceiptCapture | null>(null);

  useEffect(() => {
    if (!capture) {
      startedCaptureRef.current = null;
      reset();
    }
  }, [capture, reset]);

  const startScan = useCallback(
    (selected: ReceiptCapture) => {
      // StrictMode와 결과 화면 재진입에서도 같은 선택에 대한 POST와 E28은 한 번만 실행한다.
      if (startedCaptureRef.current === selected) return;
      startedCaptureRef.current = selected;
      mutate(selected);
    },
    [mutate],
  );

  let scan: ReceiptScanState = { status: "idle" };
  // 새 사진을 선택한 직후 이전 요청의 응답·오류를 잠깐 보여 주지 않는다.
  if (capture && mutation.variables === capture) {
    if (mutation.isSuccess) scan = { status: "success", data: mutation.data };
    else if (mutation.isError) scan = { status: "error", error: mutation.error };
    else if (mutation.isPending) scan = { status: "pending" };
  }

  return <ReceiptScanContext value={{ scan, startScan }}>{children}</ReceiptScanContext>;
}
