import { useEffect } from "react";
import { usePathname } from "next/navigation";

import { useTimedToast } from "@/hooks/useTimedToast";
import { hasFlashToast, subscribeFlashToast, takeFlashToast } from "@/lib/flash-toast";

type Shown = { message: string; variant: "default" | "success" | "error" };

/** showFlashToast로 쌓인 토스트를 하나씩 꺼내 띄운다. 보이는 동안 들어온 것은 사라진 뒤 이어서 띄운다 */
export function useFlashToastHost() {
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

  return toast;
}
