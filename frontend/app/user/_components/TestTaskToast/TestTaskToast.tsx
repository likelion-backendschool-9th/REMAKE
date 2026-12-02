"use client";

import { useEffect, useSyncExternalStore } from "react";

import { Toast } from "@/components/Toast/Toast";
import { useHasTestSession } from "@/hooks/useHasTestSession";
import { useTimedToast } from "@/hooks/useTimedToast";
import { todayInKst } from "@/lib/dayjs";
import {
  getTestSession,
  subscribeTestSession,
  subscribeTestTaskCompleted,
  type TestTaskId,
} from "@/lib/test-session";

import styles from "./TestTaskToast.module.css";

const MESSAGES: Record<TestTaskId, string> = {
  recipe: "AI 레시피 과제를 완료했어요",
  receipt: "영수증 등록 과제를 완료했어요",
  "meal-plan": "AI 식단표 과제를 완료했어요",
};

/**
 * 1·2차 테스트 중 과제가 자동 체크(#453)로 새로 완료될 때 /user 화면 위쪽에 잠깐 뜨는 과제별 완료 토스트(#480).
 * 다른 토스트와 같은 시간 뒤 닫히고, 새로고침·화면 이동 뒤에는 다시 보이지 않는다. 3개째는 "평가 하기"(TestRatingPrompt)가 대신한다.
 * 테스트 세션이 없으면 알림이 오지 않고, 이 탭에서 /test로 들어오지 않았으면(남은 테스트 세션) 그리지 않는다. 테스트가 끝나면 지운다(#379).
 */
export function TestTaskToast() {
  const toast = useTimedToast<string>();
  const { show } = toast;
  const testing = useHasTestSession();
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  // "평가 하기" 토스트(TestRatingPrompt)와 같은 자리라, 그것이 보이는 동안은 과제별 토스트를 그리지 않는다
  const ratingPromptVisible = session?.ratingPrompt === true && session.startedOn === todayInKst();

  useEffect(() => subscribeTestTaskCompleted((taskId) => show(MESSAGES[taskId])), [show]);

  return (
    <div className={styles.area} role="status" aria-live="polite">
      {testing && toast.value && !ratingPromptVisible && (
        <Toast variant="success" isLeaving={toast.isLeaving} onLeft={toast.remove}>
          {toast.value}
        </Toast>
      )}
    </div>
  );
}
