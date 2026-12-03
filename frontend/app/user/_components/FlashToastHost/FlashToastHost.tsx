"use client";

import { useEffect } from "react";
import { usePathname } from "next/navigation";

import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { hasFlashToast, subscribeFlashToast, takeFlashToast } from "@/lib/flash-toast";

import styles from "./FlashToastHost.module.css";

type Shown = { message: string; variant: "default" | "success" | "error" };

/**
 * /user 공통 레이아웃에 한 번 두는 토스트 자리.
 * showFlashToast로 넣은 토스트를 띄운다(화면 이동 직전·식단표 결과 등).
 * 화면 안 토스트(각 화면 toastArea)보다 한 단 위에 쌓여 겹쳐 읽히지 않게 한다.
 */
export function FlashToastHost() {
  const pathname = usePathname();
  const toast = useTimedToast<Shown>();
  const { show, value } = toast;

  useEffect(() => {
    const flush = () => {
      // 보이는 중이거나 내려가는 중이면 다음 건은 끝난 뒤에
      if (value) return;
      const next = takeFlashToast(pathname);
      if (next) show({ message: next.message, variant: next.variant });
    };
    flush();
    return subscribeFlashToast(flush);
  }, [pathname, show, value]);

  // 토스트가 사라진 뒤 큐에 남은 게 있으면 이어서 띄운다
  useEffect(() => {
    if (value || !hasFlashToast()) return;
    const next = takeFlashToast(pathname);
    if (next) show({ message: next.message, variant: next.variant });
  }, [value, pathname, show]);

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
