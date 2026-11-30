"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useScreen } from "@/hooks/useScreen";
import { getErrorMessage } from "@/lib/error-messages";

import { useScanCapture } from "../../../_lib/capture";
import { SCAN_PATH } from "../../../_lib/scan";
import { useReceiptScan } from "../../../_lib/scan-state";
import { ReceiptResultContainer } from "../ReceiptResultContainer/ReceiptResultContainer";

import styles from "./ReceiptScanResultContainer.module.css";

/** 실제 경로의 OCR 요청·로딩·실패 연결. 마크업 미리보기는 기존 ReceiptResultContainer를 쓴다. */
export function ReceiptScanResultContainer() {
  const { capture } = useScanCapture();
  const { scan, startScan } = useReceiptScan();
  const router = useRouter();
  const loading = capture !== null && (scan.status === "idle" || scan.status === "pending");

  useScreen("receipt_loading", loading);
  useScreen("receipt_scan_error", capture !== null && scan.status === "error");

  useEffect(() => {
    if (capture) startScan(capture);
  }, [capture, startScan]);

  if (loading) return <ReceiptResultContainer />;

  const retake = <Button onClick={() => router.replace(SCAN_PATH)}>영수증 다시 찍기</Button>;

  return (
    <>
      <SubHeader title="영수증" onBack={() => router.replace("/user/receipt/receipts")} />
      <main className={styles.main}>
        {!capture ? (
          <ResultState
            variant="info"
            title="영수증 사진을 선택해 주세요"
            description="사진을 찍거나 앨범에서 골라 주세요."
            action={retake}
          />
        ) : scan.status === "error" ? (
          <ResultState variant="error" title={getErrorMessage(scan.error)} action={retake} />
        ) : scan.status === "success" ? (
          // #101에서 scan.data를 결과·편집 화면에 바인딩한다. 성공 후 스켈레톤에 멈추지 않게 한다.
          <ResultState
            variant="info"
            title="영수증을 읽었어요"
            description={`식재료 ${scan.data.items.length}개를 확인했어요.`}
            action={retake}
          />
        ) : null}
      </main>
    </>
  );
}
