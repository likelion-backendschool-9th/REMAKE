"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { replaceBack } from "@/lib/nav-transition";

import { SCAN_PATH, SCAN_RESULT_PATH } from "../../_lib/scan";
import { useReceiptScan } from "../../_lib/scan-state";

/** 새로고침·잘못된 순서로 접근하면 끝없는 스켈레톤 대신 결과나 촬영으로 돌아간다. */
export function useReceiptItemRoute(index?: number) {
  const { result } = useReceiptScan();
  const router = useRouter();
  const valid =
    result !== null &&
    (index === undefined || (Number.isInteger(index) && index >= 0 && index < result.items.length));
  useEffect(() => {
    if (!valid) replaceBack(router, result ? SCAN_RESULT_PATH : SCAN_PATH);
  }, [valid, result, router]);
  return valid ? result : null;
}
