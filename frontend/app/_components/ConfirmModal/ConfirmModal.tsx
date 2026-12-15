"use client";

import { useId, useRef } from "react";
import { createPortal } from "react-dom";

import { CloseIcon } from "@solar-icons/react/linear";

import { IconButton } from "@/components/IconButton/IconButton";
import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";

import styles from "./confirmModal.module.css";

type ConfirmModalProps = {
  isOpen: boolean;
  onClose: () => void;
  /** 왼쪽 보조 버튼 클릭 시 동작. 없으면 onClose와 같이 닫기만 한다(X·딤·Esc·뒤로 가기는 항상 onClose) */
  onCancel?: () => void;
  onConfirm: () => void;
  title: string;
  message: string;
  confirmLabel: string;
  cancelLabel?: string;
  /** 피그마 색: 기본=primary(빠른 레시피 생성), 위험=danger(영수증 삭제·로그아웃·계정 삭제) */
  tone?: "primary" | "danger";
  /** 확인 요청 중이면 버튼을 막는다. */
  isPending?: boolean;
  /** 어두운 배경을 화면 전체에 깐다. 기본은 휴대폰 화면 폭(최대 480) 안쪽만. 넓은 화면(운영자 페이지)에서 쓴다 */
  isFullScreen?: boolean;
};

/**
 * 피그마 디자인 시스템 > 6. 겹쳐 뜨는 것 > 확인 모달. 가운데 뜨는 확인창. 닫기(X)·바깥 누르기·뒤로 가기·Esc는 onClose.
 * 왼쪽 보조 버튼은 onCancel(없으면 onClose).
 * onClose에는 닫힌 상태만 반영한다(취소 기록 같은 동작을 넣지 않음). 화면이 숨겨질 때도 불리기 때문이다.
 * onConfirm에서 다른 화면으로 이동하면 먼저 닫고 이동한다.
 */
export function ConfirmModal({
  isOpen,
  onClose,
  onCancel,
  onConfirm,
  title,
  message,
  confirmLabel,
  cancelLabel = "취소하기",
  tone = "primary",
  isPending = false,
  isFullScreen = false,
}: ConfirmModalProps) {
  const layerRef = useRef<HTMLDivElement>(null);
  const titleId = useId();
  const messageId = useId();
  const isClient = useIsClient();
  useDialogLayer(isOpen && isClient, onClose, layerRef);

  // 포털은 document가 있어야 하므로 서버 렌더링에서는 그리지 않는다
  if (!isOpen || !isClient) return null;

  return createPortal(
    <div ref={layerRef} className={styles.layer} data-fullscreen={isFullScreen || undefined}>
      <div className={styles.dim} onClick={onClose} aria-hidden="true" />
      <div
        role={tone === "danger" ? "alertdialog" : "dialog"}
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={messageId}
        tabIndex={-1}
        className={styles.modal}
      >
        <div className={styles.head}>
          <h2 id={titleId} className={styles.title}>
            {title}
          </h2>
          <IconButton
            icon={<CloseIcon strokeWidth={2.25} />}
            iconSize={16}
            label="닫기"
            onClick={onClose}
            className={styles.close}
          />
        </div>
        <p id={messageId} className={styles.message}>
          {message}
        </p>
        <div className={styles.actions}>
          <button
            type="button"
            className={styles.action}
            onClick={onCancel ?? onClose}
            disabled={isPending}
            data-autofocus
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={styles.action}
            data-tone={tone}
            onClick={onConfirm}
            disabled={isPending}
            aria-busy={isPending || undefined}
          >
            {confirmLabel}
          </button>
        </div>
      </div>
    </div>,
    document.body,
  );
}
