"use client";

import { useRouter } from "next/navigation";

import { Button } from "@/components/Button/Button";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { replaceBack } from "@/lib/nav-transition";

import { useScanCapture } from "../../_lib/capture";

import styles from "./receiptScanContainer.module.css";

/** 기본 카메라는 기기가 제공한다. 사진 확인 단계를 거치지 않고 결과의 스켈레톤으로 이동한다. */
export function ReceiptScanContainer() {
  const router = useRouter();
  const { openCamera, openUpload, preparingPhoto } = useScanCapture();

  return (
    <>
      {/* 직접 접속하거나 결과에서 재촬영한 경우에도 영수증 목록으로 돌아간다. */}
      <SubHeader title="영수증 촬영" onBack={() => replaceBack(router, "/user/receipt/receipts")} />
      <main className={styles.main}>
        <p className={styles.description}>영수증을 찍거나 앨범에서 사진을 골라 주세요.</p>
        <div className={styles.actions}>
          <Button onClick={openCamera} disabled={preparingPhoto !== null}>
            {preparingPhoto === "camera" ? "사진 준비 중" : "영수증 촬영하기"}
          </Button>
          <button
            type="button"
            className={styles.upload}
            onClick={openUpload}
            disabled={preparingPhoto !== null}
          >
            {preparingPhoto === "upload" ? "사진 준비 중" : "앨범에서 선택하기"}
          </button>
        </div>
      </main>
    </>
  );
}
