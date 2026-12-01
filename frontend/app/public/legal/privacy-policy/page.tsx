import type { Metadata } from "next";

import { PRIVACY_POLICY } from "@/lib/legal/privacy-policy";

import { LegalPageContainer } from "../_components/LegalPageContainer/LegalPageContainer";

export const metadata: Metadata = {
  title: PRIVACY_POLICY.title,
  description: "REMAKE 개인정보 처리방침",
};

/** 개인정보 처리방침 공개 페이지. 구글 로그인 동의 화면 주소 */
export default function PrivacyPolicyPage() {
  return <LegalPageContainer document={PRIVACY_POLICY} />;
}
