"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";
import Link from "next/link";

import { CheckIcon } from "@solar-icons/react/linear";

import {
  dismissTestRatingPrompt,
  getTestSession,
  subscribeTestSession,
  TEST_RATING_PATH,
} from "@/lib/test-session";

import styles from "./TestRatingPrompt.module.css";

/**
 * 1·2차 테스트 중 자동 체크로 과제 3개가 다 찼을 때 /user 화면 위쪽에 뜨는 "핵심 과제를 완수 하였습니다 / 평가 하기"(피그마 테스트 페이지, #472).
 * 테스트 세션의 ratingPrompt가 켜져 있는 동안 화면을 옮기거나 새로고침해도 남고, "평가 하기"를 누르거나 다른 곳을 누르면 닫힌다.
 * 테스트 세션이 없으면(일반 사용자) 그리지 않는다. 테스트가 끝나면 /test와 함께 지운다(#379).
 */
export function TestRatingPrompt() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  const visible = session?.ratingPrompt === true;
  const toastRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!visible) return;
    // 토스트 밖을 누르면 닫는다. 토스트를 띄운 동작(저장 성공)은 이미 끝난 뒤라 그 클릭으로 닫히지 않는다
    const onClick = (event: MouseEvent) => {
      if (event.target instanceof Node && toastRef.current?.contains(event.target)) return;
      dismissTestRatingPrompt();
    };
    document.addEventListener("click", onClick);
    return () => document.removeEventListener("click", onClick);
  }, [visible]);

  return (
    <div className={styles.area} role="status" aria-live="polite">
      {visible && (
        <div ref={toastRef} className={styles.toast}>
          <p className={styles.message}>
            <CheckIcon className={styles.icon} aria-hidden="true" />
            핵심 과제를 완수 하였습니다
          </p>
          <Link href={TEST_RATING_PATH} className={styles.action} onClick={dismissTestRatingPrompt}>
            평가 하기
          </Link>
        </div>
      )}
    </div>
  );
}
