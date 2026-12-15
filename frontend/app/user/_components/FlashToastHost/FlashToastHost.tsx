"use client";

import { Toast } from "@/components/Toast/Toast";

import { useFlashToastHost } from "./hook";

import styles from "./flashToastHost.module.css";

/**
 * /user 공통 레이아웃에 한 번 두는 토스트 자리.
 * showFlashToast로 넣은 토스트를 띄운다(화면 이동 직전·식단표 결과 등).
 * 화면 안 토스트(각 화면 toastArea)보다 한 단 위에 쌓여 겹쳐 읽히지 않게 한다.
 */
export function FlashToastHost() {
  const toast = useFlashToastHost();

  return (
    <div className={styles.toastArea} role="status" aria-live="polite">
      {toast.value && (
        <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
          {toast.value.message}
        </Toast>
      )}
    </div>
  );
}
