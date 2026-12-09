"use client";

import {
  type ChangeEvent,
  type ReactNode,
  Suspense,
  useCallback,
  useEffect,
  useReducer,
  useRef,
  useState,
} from "react";
import { usePathname, useRouter } from "next/navigation";

import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { ERROR_MESSAGES } from "@/lib/error-messages";
import { pushForward, TRANSITION_FORWARD } from "@/lib/nav-transition";

import { type ReceiptCapture, ReceiptCaptureContext, type ScanMethod } from "../../_lib/capture";
import {
  RECEIPT_REGISTER_PATH,
  RECEIPT_SCAN_PATH,
  RECEIPT_SCAN_RESULT_PATH,
} from "../../_lib/paths";
import { revokeObjectUrl } from "../../scan/register/_lib/object-url";
import { prepareReceiptImage } from "./prepare-image";

import styles from "./ReceiptCaptureProvider.module.css";

/** 사진은 등록 전까지 메모리로만 유지한다. */
export function ReceiptCaptureProvider({ children }: { children: ReactNode }) {
  const [capture, setCapture] = useReducer(
    (_previous: ReceiptCapture | null, next: ReceiptCapture | null) => next,
    null,
  );
  const cameraRef = useRef<HTMLInputElement>(null);
  const uploadRef = useRef<HTMLInputElement>(null);
  const [preparingPhoto, setPreparingPhoto] = useState<ScanMethod | null>(null);
  const pendingSelection = useRef<AbortController | null>(null);
  // Suspense 안의 경로 감시 컴포넌트가 다시 마운트돼도 마지막 경로는 유지한다.
  const previousPathRef = useRef<string | null>(null);
  const router = useRouter();
  const toast = useTimedToast<string>();
  const cancelPreparation = useCallback(() => {
    if (!pendingSelection.current) return;
    pendingSelection.current.abort();
    pendingSelection.current = null;
    setPreparingPhoto(null);
  }, []);
  const clearCapture = useCallback(() => {
    cancelPreparation();
    setCapture(null);
  }, [cancelPreparation]);
  useEffect(() => () => pendingSelection.current?.abort(), []);
  const capturedImage = capture?.image;
  // 사진이 바뀌거나 지워지면(또는 영수증 화면을 떠나면) 등록하기 화면이 만든 blob 주소를 해제한다.
  useEffect(() => {
    if (!capturedImage) return;
    return () => revokeObjectUrl(capturedImage);
  }, [capturedImage]);
  const handlePathChange = useCallback(
    (pathname: string) => {
      const previousPath = previousPathRef.current;
      if (previousPath === pathname) return;
      previousPathRef.current = pathname;
      if (previousPath !== null) cancelPreparation();

      const wasInScanFlow = previousPath?.startsWith(`${RECEIPT_SCAN_PATH}/`) ?? false;
      const isInScanFlow = pathname.startsWith(`${RECEIPT_SCAN_PATH}/`);
      // 목록에서 사진을 고른 직후에는 지우지 않는다. 재촬영 진입과 결과·편집 흐름 이탈만 초기화한다.
      if (pathname === RECEIPT_SCAN_PATH || (wasInScanFlow && !isInScanFlow)) {
        clearCapture();
      }
    },
    [cancelPreparation, clearCapture],
  );

  function openInput(input: HTMLInputElement | null) {
    try {
      if (!input) throw new Error("File input is unavailable");
      // 같은 사진을 다시 선택해도 change가 발생하도록 열기 전에 비운다.
      input.value = "";
      input.click();
    } catch {
      toast.show(ERROR_MESSAGES.CAMERA_UNAVAILABLE);
    }
  }

  function startCapture(scanMethod: ScanMethod) {
    if (pendingSelection.current) return;
    openInput(scanMethod === "camera" ? cameraRef.current : uploadRef.current);
  }

  async function selectImage(event: ChangeEvent<HTMLInputElement>, scanMethod: ScanMethod) {
    const image = event.currentTarget.files?.item(0);
    event.currentTarget.value = "";
    // 취소는 오류로 처리하지 않고 현재 화면을 유지한다.
    if (!image) return;
    cancelPreparation();
    if (image.size === 0) {
      toast.show(ERROR_MESSAGES.CAMERA_UNAVAILABLE);
      return;
    }
    const selection = new AbortController();
    pendingSelection.current = selection;
    setPreparingPhoto(scanMethod);
    try {
      const preparedImage = await prepareReceiptImage(image);
      if (selection.signal.aborted) return;
      setCapture({ image: preparedImage, scanMethod });
      // 앨범에서 고른 사진은 등록하기 화면에서 확인한다(#467). 카메라로 찍은 사진은 바로 결과로 간다.
      // 결과(실패) 화면의 "갤러리에서 고르기"는 결과 화면 기록을 등록하기로 바꾼다. push면 등록하기에서 기기 뒤로 가기로
      // 결과 화면이 다시 열려 확인 없이 분석이 시작된다(PR #715 리뷰)
      if (scanMethod === "camera") {
        pushForward(router, RECEIPT_SCAN_RESULT_PATH);
      } else if (previousPathRef.current === RECEIPT_SCAN_RESULT_PATH) {
        router.replace(RECEIPT_REGISTER_PATH, { transitionTypes: [...TRANSITION_FORWARD] });
      } else {
        pushForward(router, RECEIPT_REGISTER_PATH);
      }
    } finally {
      if (pendingSelection.current === selection) {
        pendingSelection.current = null;
        setPreparingPhoto(null);
      }
    }
  }

  return (
    <ReceiptCaptureContext
      value={{
        capture,
        preparingPhoto,
        openCamera: () => startCapture("camera"),
        openUpload: () => startCapture("upload"),
        clearCapture,
      }}
    >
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
        onError={() => toast.show(ERROR_MESSAGES.CAMERA_UNAVAILABLE)}
      />
      <input
        ref={uploadRef}
        type="file"
        accept="image/*"
        hidden
        aria-label="영수증 이미지 선택"
        onChange={(event) => void selectImage(event, "upload")}
        onError={() => toast.show(ERROR_MESSAGES.CAMERA_UNAVAILABLE)}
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
