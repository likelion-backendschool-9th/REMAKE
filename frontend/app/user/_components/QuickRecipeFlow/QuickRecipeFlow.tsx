"use client";

import { useRef, useState } from "react";
import { createPortal } from "react-dom";

import { Toast } from "@/components/Toast/Toast";
import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";

import { useQuickRecipeGeneration } from "../../_hooks/useQuickRecipeGeneration";
import { QuickRecipeConfirmModal } from "../QuickRecipeConfirmModal/QuickRecipeConfirmModal";
import { RecipeGenerationStatus } from "../RecipeGenerationStatus/RecipeGenerationStatus";

import styles from "./quickRecipeFlow.module.css";

type QuickRecipeFlowProps = {
  /** false면 확인을 눌러도 요청 없이 닫는다(미리보기 app/dev) */
  live: boolean;
  /** 흐름이 끝났을 때(취소·돌아가기). 쓰는 쪽이 이 컴포넌트를 내린다 */
  onClose: () => void;
};

/**
 * 빠른 사용 버튼의 "레시피". 레시피 홈의 "빠른 레시피 생성" 카드와 같은 동작을 지금 화면에서 한다:
 * 확인 모달(딤 포함) → 생성하기 → 생성 중 화면 → 결과 화면(p4.1.3). 실패·횟수 소진이면 그 화면에서 다시 시도·돌아가기.
 * 레시피 홈은 화면 전체를 생성 화면으로 바꾸지만 여기서는 화면을 가질 수 없어서 지금 화면 위에 덮어 그린다.
 * 돌아가기·Esc·안드로이드 뒤로는 요청을 취소하고 원래 화면으로 돌아온다. 성공하면 주소가 바뀌어 버튼과 함께 내려간다.
 */
export function QuickRecipeFlow({ live, onClose }: QuickRecipeFlowProps) {
  // 확인을 누른 뒤로는 모달을 다시 열지 않는다(성공해 화면을 옮기는 동안에도 생성 중 화면을 둔다)
  const [isConfirmed, setIsConfirmed] = useState(false);
  const toast = useTimedToast<string>();
  const generation = useQuickRecipeGeneration({
    enabled: live,
    onError: (error) => toast.show(getErrorMessage(error)),
  });

  const leave = () => {
    generation.leave();
    onClose();
  };

  return (
    <>
      {/* 닫히는 순간에도 그려 두어야 모달이 "숨겨짐"으로 보고 onClose를 부르지 않는다(useDialogLayer) */}
      <QuickRecipeConfirmModal
        isOpen={!isConfirmed}
        onClose={onClose}
        onConfirm={() => {
          if (!live) {
            onClose();
            return;
          }
          // 모달을 먼저 닫고 요청을 보낸다(blueprint §7.1)
          setIsConfirmed(true);
          generation.start();
        }}
      />
      {isConfirmed && (
        <GenerationLayer
          status={generation.status === "error" ? "error" : "loading"}
          error={generation.error}
          onRetry={generation.start}
          onBack={leave}
          isPremium={generation.isPremium}
          toast={toast}
        />
      )}
    </>
  );
}

/**
 * 생성 중·실패 화면(RecipeGenerationStatus)을 지금 화면 위에 덮는 층. 뒤 화면은 inert·스크롤 잠금(useDialogLayer)
 */
function GenerationLayer({
  status,
  error,
  onRetry,
  onBack,
  isPremium,
  toast,
}: {
  status: "loading" | "error";
  error: unknown;
  onRetry: () => void;
  onBack: () => void;
  isPremium: boolean;
  toast: ReturnType<typeof useTimedToast<string>>;
}) {
  const layerRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  useDialogLayer(isClient, onBack, layerRef);

  if (!isClient) return null;

  return createPortal(
    <div ref={layerRef} className={styles.layer}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="레시피 생성"
        tabIndex={-1}
        className={styles.screen}
      >
        <RecipeGenerationStatus
          status={status}
          error={error}
          onRetry={onRetry}
          onBack={onBack}
          isPremium={isPremium}
        />
      </div>
      {/* 문구를 바꿔 끼우면 읽히도록 항상 그려 두는 영역(blueprint §6.3) */}
      <div className={styles.toastArea} aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </div>,
    document.body,
  );
}
