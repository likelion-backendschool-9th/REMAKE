import { useState, useSyncExternalStore } from "react";
import { usePathname } from "next/navigation";

import { HOME_PATH } from "@/lib/auth/login-redirect";
import { dismissCoachMark, isCoachMarkRequested, subscribeCoachMark } from "@/lib/coach-mark";

export type CoachMarkHostOptions = {
  /** 처음부터 연다. 미리보기(/dev)용 */
  initialOpen?: boolean;
};

/** 로그인·온보딩이 남긴 신호가 있고 냉장고에 있으면 가이드를 열고, 닫으면 신호를 지운다 */
export function useCoachMarkHost({ initialOpen = false }: CoachMarkHostOptions) {
  const pathname = usePathname();
  const isRequested = useSyncExternalStore(subscribeCoachMark, isCoachMarkRequested, () => false);
  const [isPreviewOpen, setIsPreviewOpen] = useState(initialOpen);
  const isOpen = isPreviewOpen || (isRequested && pathname === HOME_PATH);
  // 한 번 연 뒤에는 닫혀도 그대로 둔다(닫힐 때 CoachMark가 스스로 정리하도록)
  const [hasOpened, setHasOpened] = useState(isOpen);
  if (isOpen && !hasOpened) setHasOpened(true);

  const handleClose = () => {
    setIsPreviewOpen(false);
    dismissCoachMark();
  };

  return { hasOpened, isOpen, handleClose };
}
