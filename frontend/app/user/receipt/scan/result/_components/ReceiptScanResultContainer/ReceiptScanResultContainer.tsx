"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useHasTestSession } from "@/hooks/useHasTestSession";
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
  const { scan, startScan, result, register, isSubmitting, markResultEditable, editInfo } =
    useReceiptScan();
  const router = useRouter();
  // 테스트 중에는 테스트 영수증만 쓰므로 다시 찍기 대신 영수증 목록으로 보낸다(#480). 목록에서 다시 누르면 테스트 영수증이 첨부된다
  const isTesting = useHasTestSession();
  const loading = capture !== null && (scan.status === "idle" || scan.status === "pending");

  useScreen("receipt_loading", loading);
  useScreen("receipt_scan_error", capture !== null && scan.status === "error");

  useEffect(() => {
    if (capture) startScan(capture);
  }, [capture, startScan]);

  useEffect(() => {
    if (capture && result && !loading) markResultEditable();
  }, [capture, result, loading, markResultEditable]);

  if (loading) return <ReceiptResultContainer />;

  if (capture && result)
    return (
      <ReceiptResultContainer
        result={result}
        onRegister={register}
        onEditInfo={editInfo}
        isSubmitting={isSubmitting}
      />
    );

  const retake = isTesting ? (
    <Button onClick={() => router.replace("/user/receipt/receipts")}>영수증 목록으로</Button>
  ) : (
    <Button onClick={() => router.replace(SCAN_PATH)}>영수증 다시 찍기</Button>
  );

  return (
    <>
      <SubHeader title="영수증" onBack={() => router.replace("/user/receipt/receipts")} />
      <main className={styles.main}>
        {!capture ? (
          <ResultState
            variant="info"
            title="영수증 사진을 선택해 주세요"
            description={
              isTesting
                ? "영수증 목록에서 영수증을 다시 첨부해 주세요."
                : "사진을 찍거나 앨범에서 골라 주세요."
            }
            action={retake}
          />
        ) : scan.status === "error" ? (
          <ResultState variant="error" title={getErrorMessage(scan.error)} action={retake} />
        ) : null}
      </main>
    </>
  );
}
