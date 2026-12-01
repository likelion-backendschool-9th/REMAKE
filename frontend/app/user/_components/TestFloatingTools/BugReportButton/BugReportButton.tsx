"use client";

import { useState, useSyncExternalStore } from "react";
import { createPortal } from "react-dom";

import { BottomSheet } from "@/components/BottomSheet/BottomSheet";
import { Button } from "@/components/Button/Button";
import { OptionItem } from "@/components/OptionItem/OptionItem";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import {
  addTestBugReport,
  BUG_REPORT_PATH_MAX,
  BUG_SEVERITIES,
  type BugSeverity,
  formatBugReportAddress,
} from "@/lib/test-bug-reports";
import {
  getTestSession,
  hasTestEntered,
  subscribeTestEntered,
  subscribeTestSession,
} from "@/lib/test-session";

import { useReportTestBugMutation } from "./queries";

import styles from "./BugReportButton.module.css";

const MESSAGE_MAX = 500;

type ToastMessage = { text: string; variant: "success" | "error" };

/**
 * 1·2차 테스트 중 /user 화면 왼쪽 아래 "버그 신고" 버튼("과제 리스트" 위). 누르면 지금 페이지 주소, 설명, 심각도 4단계를 받는 바텀 시트.
 * 이 탭에서 /test를 연 뒤에만 보인다. "보내기"는 먼저 이 기기에 남기고 서버에 저장한다(#460).
 * 서버 저장이 실패해도 이 기기의 /test 목록에 "서버 저장 안 됨"으로 남는다. 내용은 이용 기록 이벤트에 넣지 않는다.
 */
export function BugReportButton() {
  const session = useSyncExternalStore(subscribeTestSession, getTestSession, () => null);
  const enteredFromTest = useSyncExternalStore(subscribeTestEntered, hasTestEntered, () => false);
  const [isOpen, setIsOpen] = useState(false);
  const [path, setPath] = useState("");
  const [message, setMessage] = useState("");
  const [severity, setSeverity] = useState<BugSeverity | null>(null);
  const report = useReportTestBugMutation();
  const toast = useTimedToast<ToastMessage>();

  if (!session || !enteredFromTest) return null;

  const open = () => {
    // 시트를 연 순간의 페이지를 신고한다(시트가 열린 동안 주소가 바뀌어도 그대로)
    setPath(`${window.location.pathname}${window.location.search}`.slice(0, BUG_REPORT_PATH_MAX));
    setIsOpen(true);
  };

  const close = () => {
    if (report.isPending) return;
    setIsOpen(false);
    setMessage("");
    setSeverity(null);
  };

  const submit = () => {
    const text = message.trim();
    if (!text || !severity || report.isPending) return;
    const localId = addTestBugReport({ loginId: session.loginId, path, severity, message: text });
    report.mutate(
      { localId, body: { severity, pagePath: path, content: text } },
      {
        onSuccess: () => toast.show({ text: "버그 신고를 보냈어요", variant: "success" }),
        onError: () =>
          toast.show({
            text: "서버에 보내지 못했어요. 이 기기에는 남겨 뒀어요",
            variant: "error",
          }),
        onSettled: () => {
          setIsOpen(false);
          setMessage("");
          setSeverity(null);
        },
      },
    );
  };

  return (
    <>
      <button type="button" className={styles.button} onClick={open}>
        버그 신고
      </button>

      <BottomSheet
        isOpen={isOpen}
        onClose={close}
        title="버그 신고"
        footer={
          <Button
            size="md"
            disabled={!message.trim() || !severity}
            isLoading={report.isPending}
            onClick={submit}
          >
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
          <div className={styles.field}>
            <span className={styles.label}>지금 페이지</span>
            <p className={styles.address}>{formatBugReportAddress(path)}</p>
          </div>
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

      {/* TestFloatingTools(.tools)가 z-index 100의 쌓임 맥락이라, 안에 두면 하단 고정 버튼(--z-fixed 200)에 가려진다.
          바텀시트처럼 body에 그린다. toast.value는 브라우저에서만 생기므로 document를 써도 된다 */}
      {toast.value &&
        createPortal(
          <div className={styles.toastArea}>
            <Toast variant={toast.value.variant} isLeaving={toast.isLeaving} onLeft={toast.remove}>
              {toast.value.text}
            </Toast>
          </div>,
          document.body,
        )}
    </>
  );
}
