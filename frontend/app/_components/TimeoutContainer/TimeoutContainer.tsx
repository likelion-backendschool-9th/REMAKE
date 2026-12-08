"use client";

import { FailurePage } from "@/components/FailurePage/FailurePage";
import { useGoBack } from "@/hooks/useGoBack";
import { HOME_PATH } from "@/lib/auth/login-redirect";

/**
 * 피그마 타임 아웃(6543:8918). 처음 불러오기가 시간 초과로 끝나면 app/error.tsx가 화면 대신 보인다(주소는 그대로).
 * ←와 아래 버튼 모두 이전 화면으로 간다. 이전 기록이 없으면 냉장고로 간다
 */
export function TimeoutContainer() {
  const goBack = useGoBack(HOME_PATH);

  return (
    <FailurePage
      headline="Time out"
      image={{ src: "/images/error/timeout-v2.webp", size: 280 }}
      title="요청에 실패했어요"
      description="네트워크를 확인해 주세요"
      action={{ label: "이전 페이지로 이동", onClick: goBack }}
      onBack={goBack}
    />
  );
}
