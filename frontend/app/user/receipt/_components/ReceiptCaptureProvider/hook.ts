import { type ChangeEvent, useCallback, useEffect, useReducer, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { useTimedToast } from "@/hooks/useTimedToast";
import { ERROR_MESSAGES } from "@/lib/error-messages";
import { pushForward } from "@/lib/nav-transition";

import type { ReceiptCapture, ScanMethod } from "../../_lib/capture";
import { RECEIPT_SCAN_PATH, RECEIPT_SCAN_RESULT_PATH } from "../../_lib/paths";
import { prepareReceiptImage } from "./prepare-image";

/** 촬영·앨범 입력, 사진 준비(prepareReceiptImage), 경로에 따른 초기화와 실패 토스트 */
export function useReceiptCaptureProvider() {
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
      // 찍은 사진과 앨범에서 고른 사진 모두 바로 분석 결과로 간다. 결과(실패) 화면의 "갤러리에서 고르기"는
      // 이미 결과 화면이라 이동하지 않고, 바뀐 사진으로 그 자리에서 다시 분석한다
      if (previousPathRef.current !== RECEIPT_SCAN_RESULT_PATH) {
        pushForward(router, RECEIPT_SCAN_RESULT_PATH);
      }
    } finally {
      if (pendingSelection.current === selection) {
        pendingSelection.current = null;
        setPreparingPhoto(null);
      }
    }
  }

  return {
    value: {
      capture,
      preparingPhoto,
      openCamera: () => startCapture("camera"),
      openUpload: () => startCapture("upload"),
      clearCapture,
    },
    cameraRef,
    uploadRef,
    handlePathChange,
    selectImage,
    showCameraError: () => toast.show(ERROR_MESSAGES.CAMERA_UNAVAILABLE),
    preparingPhoto,
    toast,
  };
}
