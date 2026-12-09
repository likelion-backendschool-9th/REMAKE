import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { useScreen } from "@/hooks/useScreen";
import { replaceBack } from "@/lib/nav-transition";

import { useScanCapture } from "../../../_lib/capture";
import { SCAN_PATH } from "../../../_lib/scan";
import { useReceiptScan } from "../../../_lib/scan-state";

const RECEIPTS_PATH = "/user/receipt/receipts";

/** 실제 경로의 OCR 요청 시작·결과 편집 가능 표시·화면 측정·이동 */
export function useReceiptScanResultContainer() {
  const { capture, openUpload, preparingPhoto } = useScanCapture();
  const { scan, startScan, result, register, isSubmitting, markResultEditable, editInfo } =
    useReceiptScan();
  const router = useRouter();
  const loading = capture !== null && (scan.status === "idle" || scan.status === "pending");

  useScreen("receipt_loading", loading);
  useScreen("receipt_scan_error", capture !== null && scan.status === "error");

  useEffect(() => {
    if (capture) startScan(capture);
  }, [capture, startScan]);

  useEffect(() => {
    if (capture && result && !loading) markResultEditable();
  }, [capture, result, loading, markResultEditable]);

  return {
    loading,
    hasCapture: capture !== null,
    scan,
    result,
    register,
    editInfo,
    isSubmitting,
    backToList: () => replaceBack(router, RECEIPTS_PATH),
    retake: () => replaceBack(router, SCAN_PATH),
    galleryAction: {
      onClick: openUpload,
      disabled: preparingPhoto !== null,
    },
  };
}
