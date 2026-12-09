import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { AccountDeletionContainer } from "./_components/AccountDeletionContainer/AccountDeletionContainer";

export const metadata: Metadata = {
  title: "계정 삭제",
  robots: { index: false },
};

/** p1.3.3 계정 삭제 이메일 인증번호(카카오·구글). 재전송은 API 9, 삭제는 API 10(live) */
export default function AccountDeletionPage() {
  return (
    <PageTransition>
      <AccountDeletionContainer live />
    </PageTransition>
  );
}
