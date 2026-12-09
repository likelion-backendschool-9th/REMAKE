"use client";

import { useSyncExternalStore } from "react";
import Link from "next/link";

import { CheckIcon } from "@solar-icons/react/linear";

import { useHasTestSession } from "@/hooks/useHasTestSession";
import { todayInKst } from "@/lib/dayjs";
import { TRANSITION_FORWARD } from "@/lib/nav-transition";
import {
  dismissTestRatingPrompt,
  getTestSession,
  subscribeTestSession,
  TEST_RATING_PATH,
} from "@/lib/test-session";

import styles from "./TestRatingPrompt.module.css";

/**
 * 1·2차 테스트 중 자동 체크로 과제 3개가 다 찼을 때 /user 화면 위쪽에 뜨는 "핵심 과제를 완수했어요 / 평가하기"(피그마 테스트 페이지, #472).
 * 테스트 세션의 ratingPrompt가 켜져 있는 동안 화면을 옮기거나 새로고침해도 남는다. 테스터가 읽기 전에 사라지지 않게
 * 바깥을 눌러도 닫지 않고, "평가하기"를 누르거나 별점 페이지에 들어갔을 때만 닫는다(12/1 결정, 피그마에 닫기 버튼 없음).
 * 테스트 세션이 없거나(일반 사용자) 이 탭에서 /test로 들어오지 않았으면(남은 테스트 세션) 그리지 않는다. 테스트가 끝나면 /test와 함께 지운다(#379).
 */
export function TestRatingPrompt() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  const testing = useHasTestSession();
  // 날짜가 바뀐 세션(1차에 받고 평가하지 않은 토스트)은 /test를 열거나 자동 체크가 켜지기 전이라도 보이지 않게 한다(#453 startedOn)
  const visible = testing && session?.ratingPrompt === true && session.startedOn === todayInKst();

  return (
    <div className={styles.area} role="status" aria-live="polite">
      {visible && (
        <div className={styles.toast}>
          <p className={styles.message}>
            <CheckIcon className={styles.icon} aria-hidden="true" />
            핵심 과제를 완수했어요
          </p>
          <Link
            href={TEST_RATING_PATH}
            className={styles.action}
            onClick={dismissTestRatingPrompt}
            transitionTypes={[...TRANSITION_FORWARD]}
          >
            평가하기
          </Link>
        </div>
      )}
    </div>
  );
}
