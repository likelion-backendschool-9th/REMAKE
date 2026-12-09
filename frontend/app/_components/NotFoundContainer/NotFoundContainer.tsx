"use client";

import { useRouter } from "next/navigation";

import { FailurePage } from "@/components/FailurePage/FailurePage";
import { useGoBack } from "@/hooks/useGoBack";
import { HOME_PATH } from "@/lib/auth/login-redirect";

/** 피그마 404(6543:8903). 없는 주소와 notFound()가 보이는 화면(app/not-found.tsx) */
export function NotFoundContainer() {
  const router = useRouter();
  const goBack = useGoBack(HOME_PATH);

  return (
    <FailurePage
      headline="404 Error"
      image={{ src: "/images/error/not-found-v2.webp", size: 280 }}
      title="잘못된 주소로 접근하셨어요"
      description="주소를 확인해 주세요"
      action={{ label: "냉장고로 돌아가기", onClick: () => router.replace(HOME_PATH) }}
      onBack={goBack}
    />
  );
}
