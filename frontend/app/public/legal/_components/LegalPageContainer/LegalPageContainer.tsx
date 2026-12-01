"use client";

import { useRouter } from "next/navigation";

import { LegalDocument } from "@/components/LegalDocument/LegalDocument";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { LOGIN_PATH } from "@/lib/auth/login-redirect";
import type { LegalDocumentData } from "@/lib/legal/types";

import styles from "./LegalPageContainer.module.css";

type LegalPageContainerProps = {
  document: LegalDocumentData;
};

/**
 * 이용 약관·개인정보 처리방침 공개 페이지. 로그인 없이 연다.
 * 구글 소셜 로그인 동의 화면에 이 주소를 넣는다.
 */
export function LegalPageContainer({ document }: LegalPageContainerProps) {
  const router = useRouter();

  return (
    <>
      <SubHeader title={document.title} onBack={() => router.push(LOGIN_PATH)} />
      <main className={styles.main}>
        <LegalDocument document={document} />
      </main>
    </>
  );
}
