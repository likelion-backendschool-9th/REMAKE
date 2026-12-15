"use client";

import dynamic from "next/dynamic";

import { reloadOnImportError } from "@/lib/lazy-import";

import { type CoachMarkHostOptions, useCoachMarkHost } from "./hook";

// 온보딩 직후 한 번만 뜨는 가이드라 모든 /user 화면의 첫 로딩에 싣지 않고, 처음 열 때 받는다(#537).
// 배포로 옛 조각 주소가 사라져 받지 못하면 한 번 새로고침해 새 버전을 받는다(lib/lazy-import)
const CoachMark = dynamic(
  reloadOnImportError(() => import("../CoachMark/CoachMark").then((mod) => mod.CoachMark)),
  { ssr: false },
);

/**
 * /user 공통 레이아웃에 한 번 두는 사용 가이드(코치 마크) 자리.
 * 로그인 성공·온보딩 "완료"가 남긴 신호(lib/coach-mark)가 있으면 냉장고에 도착했을 때 띄운다.
 * 닫으면 신호를 지워 다음 로그인 전까지 냉장고를 오가도 다시 뜨지 않는다.
 */
export function CoachMarkHost(options: CoachMarkHostOptions) {
  const { hasOpened, isOpen, handleClose } = useCoachMarkHost(options);

  if (!hasOpened) return null;
  return <CoachMark isOpen={isOpen} onClose={handleClose} />;
}
