"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import { ResultState } from "@/components/ResultState/ResultState";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useHasTestSession } from "@/hooks/useHasTestSession";
import { useScreen } from "@/hooks/useScreen";
import { replaceBack } from "@/lib/nav-transition";

import { useScanCapture } from "../../../_lib/capture";
import { SCAN_PATH } from "../../../_lib/scan";
import { useReceiptScan } from "../../../_lib/scan-state";
import { ReceiptResultContainer } from "../ReceiptResultContainer/ReceiptResultContainer";
import { ReceiptScanFailure } from "../ReceiptScanFailure/ReceiptScanFailure";

import styles from "./ReceiptScanResultContainer.module.css";

const RECEIPTS_PATH = "/user/receipt/receipts";

/** 실제 경로의 OCR 요청·로딩·실패 연결. 마크업 미리보기는 기존 ReceiptResultContainer를 쓴다. */
export function ReceiptScanResultContainer() {
  const { capture, openUpload, preparingPhoto } = useScanCapture();
  const { scan, startScan, result, register, isSubmitting, markResultEditable, editInfo } =
    useReceiptScan();
  const router = useRouter();
  // 테스트 중에는 테스트 영수증만 쓰므로 다시 찍기 대신 영수증 목록으로 보낸다(#480). 목록에서 다시 누르면 테스트 영수증이 첨부된다
  const isTesting = useHasTestSession();
  // 실패 화면의 "갤러리에서 고르기"로 사진을 고르는 중인지. 앨범 사진은 등록하기 화면에서 확인한 뒤 분석하므로(#467),
  // 고른 사진이 이 화면을 떠나기 전에 들어와도 바로 분석하지 않는다. 로딩 조건에도 넣어, 등록하기로 넘어가기 전 한 번 더
  // 그려질 때 OCR 스켈레톤과 receipt_loading 화면 진입 이벤트가 나가지 않게 한다(PR #715 리뷰). state라 그때 다시 그린다
  const [pickingFromGallery, setPickingFromGallery] = useState(false);
  const loading =
    capture !== null &&
    !pickingFromGallery &&
    (scan.status === "idle" || scan.status === "pending");

  useScreen("receipt_loading", loading);
  useScreen("receipt_scan_error", capture !== null && scan.status === "error");

  useEffect(() => {
    if (capture && !pickingFromGallery) startScan(capture);
  }, [capture, pickingFromGallery, startScan]);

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

  const backToList = () => replaceBack(router, RECEIPTS_PATH);
  const retakeAction = isTesting
    ? { label: "영수증 목록으로", onClick: backToList }
    : { label: "영수증 다시 찍기", onClick: () => replaceBack(router, SCAN_PATH) };

  // 테스트 중에는 앨범을 열지 않고 테스트 영수증을 붙이므로(ReceiptCaptureProvider) 갤러리 버튼을 숨긴다
  const galleryAction = isTesting
    ? undefined
    : {
        onClick: () => {
          setPickingFromGallery(true);
          openUpload();
        },
        disabled: preparingPhoto !== null,
      };

  // 피그마 p3.3-요청 실패: 실패 이유(code)마다 문구가 다르다
  if (capture && scan.status === "error")
    return (
      <ReceiptScanFailure
        error={scan.error}
        action={retakeAction}
        galleryAction={galleryAction}
        onBack={backToList}
      />
    );

  return (
    <>
      <SubHeader title="영수증" onBack={backToList} />
      <main className={styles.main}>
        {!capture && (
          <ResultState
            variant="info"
            title="영수증 사진을 선택해 주세요"
            description={
              isTesting
                ? "영수증 목록에서 영수증을 다시 첨부해 주세요."
                : "사진을 찍거나 앨범에서 골라 주세요."
            }
            action={<Button onClick={retakeAction.onClick}>{retakeAction.label}</Button>}
          />
        )}
      </main>
    </>
  );
}
