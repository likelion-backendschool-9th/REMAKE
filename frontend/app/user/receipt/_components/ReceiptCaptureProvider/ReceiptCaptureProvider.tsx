"use client";

import { type ReactNode, Suspense, useEffect } from "react";
import { usePathname } from "next/navigation";

import { Toast } from "@/components/Toast/Toast";

import { ReceiptCaptureContext } from "../../_lib/capture";
import { useReceiptCaptureProvider } from "./hook";

import styles from "./receiptCaptureProvider.module.css";

/** 사진은 등록 전까지 메모리로만 유지한다(useReceiptCaptureProvider). */
export function ReceiptCaptureProvider({ children }: { children: ReactNode }) {
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const {
    value,
    cameraRef,
    uploadRef,
    handlePathChange,
    selectImage,
    showCameraError,
    preparingPhoto,
    toast,
  } = useReceiptCaptureProvider();

  return (
    <ReceiptCaptureContext value={value}>
      {/* 동적 [id] 경로에서도 화면 전체가 usePathname 때문에 멈추지 않게 한다. */}
      <Suspense fallback={null}>
        <CaptureLifecycle onPathChange={handlePathChange} />
      </Suspense>
      {children}
      <input
        ref={cameraRef}
        type="file"
        accept="image/*"
        capture="environment"
        hidden
        aria-label="영수증 촬영"
        onChange={(event) => void selectImage(event, "camera")}
        onError={showCameraError}
      />
      <input
        ref={uploadRef}
        type="file"
        accept="image/*"
        hidden
        aria-label="영수증 이미지 선택"
        onChange={(event) => void selectImage(event, "upload")}
        onError={showCameraError}
      />
      <div className={styles.toast} aria-live="polite" aria-atomic="true">
        {preparingPhoto && <span className={styles.srOnly}>사진 준비 중</span>}
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </ReceiptCaptureContext>
  );
}

function CaptureLifecycle({ onPathChange }: { onPathChange: (pathname: string) => void }) {
  const pathname = usePathname();

  useEffect(() => {
    onPathChange(pathname);
  }, [pathname, onPathChange]);

  return null;
}
