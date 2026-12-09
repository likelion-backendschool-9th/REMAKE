import { useRef, useState } from "react";

import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessage } from "@/lib/error-messages";

import { useQuickRecipeGeneration } from "../../_hooks/useQuickRecipeGeneration";

export type QuickRecipeFlowOptions = {
  /** false면 확인을 눌러도 요청 없이 닫는다(미리보기 app/dev) */
  live: boolean;
  /** 흐름이 끝났을 때(취소·돌아가기). 쓰는 쪽이 이 컴포넌트를 내린다 */
  onClose: () => void;
};

/** 확인 모달 → 생성 요청 → 생성 중·실패 화면으로 이어지는 빠른 레시피 생성 흐름 */
export function useQuickRecipeFlow({ live, onClose }: QuickRecipeFlowOptions) {
  // 확인을 누른 뒤로는 모달을 다시 열지 않는다(성공해 화면을 옮기는 동안에도 생성 중 화면을 둔다)
  const [isConfirmed, setIsConfirmed] = useState(false);
  const toast = useTimedToast<string>();
  const generation = useQuickRecipeGeneration({
    enabled: live,
    onError: (error) => toast.show(getErrorMessage(error)),
  });

  const confirm = () => {
    if (!live) {
      onClose();
      return;
    }
    // 모달을 먼저 닫고 요청을 보낸다(blueprint §7.1)
    setIsConfirmed(true);
    generation.start();
  };

  const leave = () => {
    generation.leave();
    onClose();
  };

  return {
    isConfirmed,
    confirm,
    leave,
    status: generation.status === "error" ? ("error" as const) : ("loading" as const),
    error: generation.error,
    retry: generation.start,
    isPremium: generation.isPremium,
    toast,
  };
}

/** 생성 중·실패 화면을 덮는 층의 뒤 화면 inert·스크롤 잠금·뒤로 가기(useDialogLayer) */
export function useGenerationLayer(onBack: () => void) {
  const layerRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  useDialogLayer(isClient, onBack, layerRef);
  return { layerRef, isClient };
}
