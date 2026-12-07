"use client";

import { ConfirmModal } from "@/components/ConfirmModal/ConfirmModal";
import { useScreen } from "@/hooks/useScreen";

type QuickRecipeConfirmModalProps = {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => void;
};

/**
 * 피그마 p4.1-레시피-빠른 레시피 생성. 빠른 생성(API 28) 전에 하루 횟수를 차감한다고 알리는 확인 모달(딤 포함).
 * 레시피 홈의 "빠른 레시피 생성" 카드와 빠른 사용 버튼의 "레시피"가 같이 쓴다.
 * onConfirm에서는 모달을 먼저 닫고 요청을 보낸다(blueprint §7.1).
 */
export function QuickRecipeConfirmModal({
  isOpen,
  onClose,
  onConfirm,
}: QuickRecipeConfirmModalProps) {
  // 주소가 없는 화면이라 열린 동안 화면 코드를 바꾼다(screen_viewed, X-Screen)
  useScreen("recipe_create", isOpen);
  return (
    <ConfirmModal
      isOpen={isOpen}
      onClose={onClose}
      onConfirm={onConfirm}
      title="빠른 레시피 생성"
      message="가구원 수와 냉장고의 재료에 맞게 레시피를 생성합니다. 레시피를 생성하면 하루 생성 횟수를 차감합니다. 생성하시겠습니까?"
      confirmLabel="생성하기"
    />
  );
}
