"use client";

import { useEffect } from "react";
import { usePathname } from "next/navigation";

import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { subscribeFlashToast, takeFlashToast } from "@/lib/flash-toast";

import styles from "./FlashToastHost.module.css";

type Shown = { message: string; variant: "default" | "success" | "error" };

/**
 * /user 공통 레이아웃에 한 번 두는 토스트 자리. 앞 화면이 showFlashToast로 남긴 토스트를 옮겨 간 화면에서 띄운다
 * (lib/flash-toast.ts). 레이아웃은 화면을 옮겨도 남아 있어서 이동 직전에 남긴 토스트도 놓치지 않는다.
 * 화면 안 토스트(각 화면의 toastArea)와 같은 자리(아래쪽 16)에 뜬다.
 */
export function FlashToastHost() {
  const pathname = usePathname();
  const toast = useTimedToast<Shown>();
  const { show } = toast;

  useEffect(() => {
    const flush = () => {
      const next = takeFlashToast(pathname);
      if (next) show({ message: next.message, variant: next.variant });
    };
    flush();
    return subscribeFlashToast(flush);
  }, [pathname, show]);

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
