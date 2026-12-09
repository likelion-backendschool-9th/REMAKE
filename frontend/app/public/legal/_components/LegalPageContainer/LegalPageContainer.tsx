"use client";

import { LegalDocument } from "@/components/LegalDocument/LegalDocument";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useGoBack } from "@/hooks/useGoBack";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import type { LegalDocumentData } from "@/lib/legal/types";

import styles from "./legalPageContainer.module.css";

type LegalPageContainerProps = {
  document: LegalDocumentData;
};

/**
 * 이용 약관·개인정보 처리방침 공개 페이지. 로그인 없이 연다.
 * 구글 소셜 로그인 동의 화면에 이 주소를 넣는다.
 * 뒤로 가기는 들어온 화면(로그인, 계정 설정, 사이트맵 등)으로 돌아간다. 주소로 바로 열어 이전 기록이 없을 때만 로그인 화면으로 간다.
 */
export function LegalPageContainer({ document }: LegalPageContainerProps) {
  const goBack = useGoBack(LOGIN_PATH);

  return (
    <>
      <SubHeader title={document.title} onBack={goBack} />
      <main className={styles.main}>
        <LegalDocument document={document} />
      </main>
    </>
  );
}
