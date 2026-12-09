"use client";

import { useState, useSyncExternalStore } from "react";
import dynamic from "next/dynamic";
import { usePathname } from "next/navigation";

import { HOME_PATH } from "@/lib/auth/login-redirect";
import {
  COACH_MARK_EVERY_VISIT,
  dismissCoachMark,
  isCoachMarkRequested,
  subscribeCoachMark,
} from "@/lib/coach-mark";
import { reloadOnImportError } from "@/lib/lazy-import";

// 온보딩 직후 한 번만 뜨는 가이드라 모든 /user 화면의 첫 로딩에 싣지 않고, 처음 열 때 받는다(#537).
// 배포로 옛 조각 주소가 사라져 받지 못하면 한 번 새로고침해 새 버전을 받는다(lib/lazy-import)
const CoachMark = dynamic(
  reloadOnImportError(() => import("../CoachMark/CoachMark").then((mod) => mod.CoachMark)),
  { ssr: false },
);

type CoachMarkHostProps = {
  /** 처음부터 연다. 미리보기(/dev)용 */
  initialOpen?: boolean;
};

/**
 * /user 공통 레이아웃에 한 번 두는 사용 가이드(코치 마크) 자리.
 * 온보딩 "완료"가 남긴 신호(lib/coach-mark)가 있으면 냉장고에 도착했을 때 띄운다. 닫으면 신호를 지워 다시 뜨지 않는다.
 * COACH_MARK_EVERY_VISIT이면 신호 없이도 냉장고에 들어올 때마다 띄우고, 닫으면 냉장고를 떠났다 돌아올 때까지 다시 띄우지 않는다.
 */
export function CoachMarkHost({ initialOpen = false }: CoachMarkHostProps) {
  const pathname = usePathname();
  const isRequested = useSyncExternalStore(subscribeCoachMark, isCoachMarkRequested, () => false);
  const [isPreviewOpen, setIsPreviewOpen] = useState(initialOpen);
  // 이번 냉장고 방문에서 닫았는지. 냉장고를 떠나면 지워서 다음 방문에 다시 띄운다
  const [isDismissedThisVisit, setIsDismissedThisVisit] = useState(false);
  const isOnHome = pathname === HOME_PATH;
  if (!isOnHome && isDismissedThisVisit) setIsDismissedThisVisit(false);
  const isOpen =
    isPreviewOpen ||
    (isOnHome && (isRequested || (COACH_MARK_EVERY_VISIT && !isDismissedThisVisit)));
  // 한 번 연 뒤에는 닫혀도 그대로 둔다(닫힐 때 CoachMark가 스스로 정리하도록)
  const [hasOpened, setHasOpened] = useState(isOpen);
  if (isOpen && !hasOpened) setHasOpened(true);

  const handleClose = () => {
    setIsPreviewOpen(false);
    setIsDismissedThisVisit(true);
    dismissCoachMark();
  };

  if (!hasOpened) return null;
  return <CoachMark isOpen={isOpen} onClose={handleClose} />;
}
