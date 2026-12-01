"use client";

import { useState, useSyncExternalStore } from "react";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { OptionItem } from "@/components/OptionItem/OptionItem";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import {
  addTestBugReport,
  BUG_SEVERITIES,
  type BugSeverity,
} from "@/lib/test-bug-reports";
import {
  getTestSession,
  hasTestEntered,
  subscribeTestEntered,
  subscribeTestSession,
} from "@/lib/test-session";

import styles from "./BugReportButton.module.css";

const MESSAGE_MAX = 500;

/**
 * 1·2차 테스트 중 /user 화면 오른쪽 아래 "버그 신고" 버튼. 누르면 설명과 심각도 4단계를 받는 바텀 시트.
 * 이 탭에서 /test를 연 뒤에만 보인다. 신고는 이 기기에만 남고, 이용 기록 이벤트에는 넣지 않는다.
 */
export function BugReportButton() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  const enteredFromTest = useSyncExternalStore(subscribeTestEntered, hasTestEntered, () => false);
  const [isOpen, setIsOpen] = useState(false);
  const [message, setMessage] = useState("");
  const [severity, setSeverity] = useState<BugSeverity | null>(null);
  const toast = useTimedToast<string>();

  if (!session || !enteredFromTest) return null;

  const close = () => {
    setIsOpen(false);
    setMessage("");
    setSeverity(null);
  };

  const submit = () => {
    const text = message.trim();
    if (!text || !severity) return;
    addTestBugReport({
      loginId: session.loginId,
      path: `${window.location.pathname}${window.location.search}`,
      severity,
      message: text,
    });
    close();
    toast.show("버그 신고를 남겼어요");
  };

  return (
    <>
      <button type="button" className={styles.button} onClick={() => setIsOpen(true)}>
        버그 신고
      </button>

      <BottomSheet
        isOpen={isOpen}
        onClose={close}
        title="버그 신고"
        footer={
          <Button size="md" disabled={!message.trim() || !severity} onClick={submit}>
            보내기
          </Button>
        }
      >
        <form
          className={styles.form}
          onSubmit={(event) => {
            event.preventDefault();
            submit();
          }}
        >
          <label className={styles.field}>
            <span className={styles.label}>무슨 일이 있었나요?</span>
            <textarea
              className={styles.textarea}
              value={message}
              maxLength={MESSAGE_MAX}
              rows={4}
              placeholder="화면에서 본 그대로 적어 주세요"
              onChange={(event) => setMessage(event.target.value)}
            />
          </label>
          <fieldset className={styles.levels}>
            <legend className={styles.label}>얼마나 심각한가요?</legend>
            {BUG_SEVERITIES.map((item) => (
              <OptionItem
                key={item.id}
                name="bug-severity"
                value={item.id}
                checked={severity === item.id}
                onChange={() => setSeverity(item.id)}
              >
                {item.label}
              </OptionItem>
            ))}
          </fieldset>
        </form>
      </BottomSheet>

      {toast.value && (
        <div className={styles.toastArea}>
          <Toast variant="success" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        </div>
      )}
    </>
  );
}
