"use client";

import { useState, useSyncExternalStore } from "react";
import { usePathname } from "next/navigation";

import { HOME_PATH } from "@/lib/auth/login-redirect";
import { dismissCoachMark, isCoachMarkRequested, subscribeCoachMark } from "@/lib/coach-mark";

import { CoachMark } from "../CoachMark/CoachMark";

type CoachMarkHostProps = {
  /** 처음부터 연다. 미리보기(/dev)용 */
  initialOpen?: boolean;
};

/**
 * /user 공통 레이아웃에 한 번 두는 사용 가이드(코치 마크) 자리.
 * 온보딩 "완료"가 남긴 신호(lib/coach-mark)가 있으면 냉장고에 도착했을 때 띄운다. 닫으면 신호를 지워 다시 뜨지 않는다.
 */
export function CoachMarkHost({ initialOpen = false }: CoachMarkHostProps) {
  const pathname = usePathname();
  const isRequested = useSyncExternalStore(subscribeCoachMark, isCoachMarkRequested, () => false);
  const [isPreviewOpen, setIsPreviewOpen] = useState(initialOpen);

  const handleClose = () => {
    setIsPreviewOpen(false);
    dismissCoachMark();
  };

  return (
    <CoachMark
      isOpen={isPreviewOpen || (isRequested && pathname === HOME_PATH)}
      onClose={handleClose}
    />
  );
}
