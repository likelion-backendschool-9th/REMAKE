import type { Metadata } from "next";

import { TERMS_OF_SERVICE } from "@/lib/legal/terms-of-service";

import { LegalPageContainer } from "../_components/LegalPageContainer/LegalPageContainer";

export const metadata: Metadata = {
  title: TERMS_OF_SERVICE.title,
  description: "REMAKE 이용 약관",
};

/** 이용 약관 공개 페이지. 구글 로그인 동의 화면 주소 */
export default function TermsOfServicePage() {
  return <LegalPageContainer document={TERMS_OF_SERVICE} />;
}
