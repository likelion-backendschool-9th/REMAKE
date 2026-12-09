"use client";

import { useId } from "react";
import { createPortal } from "react-dom";

import { OverlayScroll } from "@/components/OverlayScroll/OverlayScroll";
import { Stepper } from "@/components/Stepper/Stepper";
import { TextButton } from "@/components/TextButton/TextButton";
import { TextField } from "@/components/TextField/TextField";

import {
  MAX_ADJUST,
  type QuotaAdjustmentModalOptions,
  REASON_MAX_LENGTH,
  useQuotaAdjustmentModal,
} from "./hook";

import styles from "./quotaAdjustmentModal.module.css";

export function QuotaAdjustmentModal({
  userId,
  ...options
}: QuotaAdjustmentModalOptions & {
  userId: number;
}) {
  const titleId = useId();
  const descriptionId = useId();
  // ref는 따로 꺼낸다. 한 객체로 받으면 react-hooks/refs가 렌더 중 ref 접근으로 본다
  const {
    layerRef,
    isClient,
    register,
    delta,
    setDelta,
    minDelta,
    reasonError,
    trapFocus,
    submit,
  } = useQuotaAdjustmentModal(options);
  if (!isClient) return null;

  return createPortal(
    <div className={styles.layer} ref={layerRef}>
      <div className={styles.dim} aria-hidden="true" onClick={options.onClose} />
      <OverlayScroll
        as="form"
        className={styles.modal}
        contentClassName={styles.scrollBody}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={descriptionId}
        tabIndex={-1}
        onKeyDown={trapFocus}
        onSubmit={submit}
      >
        <h2 id={titleId}>생성 횟수 조정</h2>
        <p id={descriptionId}>
          회원 #{userId} · 지금 남은 보상 생성 횟수 {options.remaining}회
        </p>
        <div className={styles.stepperRow}>
          <span>늘리거나 줄일 횟수</span>
          <Stepper
            label="조정 횟수"
            value={delta}
            min={minDelta}
            max={MAX_ADJUST}
            onChange={setDelta}
            formatValue={(value) => `${value > 0 ? "+" : ""}${value}회`}
          />
        </div>
        <TextField
          label="사유(필수)"
          placeholder="조정 사유를 입력해 주세요"
          helperText="조정 이력에 남아요"
          clearable={false}
          maxLength={REASON_MAX_LENGTH}
          errorMessage={reasonError}
          {...register("reason")}
        />
        <div className={styles.actions}>
          <TextButton tone="neutral" onClick={options.onClose}>
            취소하기
          </TextButton>
          <TextButton type="submit" disabled={delta === 0}>
            조정하기
          </TextButton>
        </div>
      </OverlayScroll>
    </div>,
    document.body,
  );
}
