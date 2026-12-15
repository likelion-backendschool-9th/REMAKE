"use client";

import { Spinner } from "@/components/Spinner/Spinner";

// 냉장고 스켈레톤을 그대로 쓰려고 다른 라우트의 화면을 가져온다(blueprint §3.1 규칙 2의 예외, 2026-12-05 사용자 결정)
import { FridgeContainer } from "../../../../../../user/fridge/ingredients/_components/FridgeContainer/FridgeContainer";
import { type OAuthCallbackOptions, useOAuthCallback } from "./hook";

import styles from "./oAuthCallbackContainer.module.css";

/**
 * 소셜 인증에서 돌아온 화면(피그마 없음). 로그인(API 1)하는 동안 기다리는 모양을 보이고 바로 다음 화면으로 바꿔 간다(뒤로 가기에 남지 않게 replace).
 * 기다리는 모양: 곧 냉장고로 갈 것 같으면(이 기기에서 온보딩을 마친 계정이 로그인한 적 있고 돌아갈 주소가 없음) 냉장고 스켈레톤,
 * 아니면(처음 로그인·원래 화면으로 돌아감·네이버 재인증 삭제) 가운데 스피너. 온보딩 여부는 API 1 응답에야 알 수 있어 기기 기록으로 짐작한다.
 * 성공: 온보딩 전이면 온보딩, 아니면 로그인 화면이 넘긴 원래 주소(?next=)나 냉장고.
 * 실패·취소: 로그인 화면으로 돌아가 오류 토스트(OAUTH_FAILED 등)를 띄운다.
 * 네이버 재인증으로 계정 삭제를 시작한 것이면(#98) 로그인 대신 삭제(API 10)하고 로그인 화면으로, 실패·취소면 설정으로 돌아간다.
 */
export function OAuthCallbackContainer(options: OAuthCallbackOptions) {
  const { opensHome } = useOAuthCallback(options);

  if (opensHome) {
    return (
      <>
        {/* 로그인 쿠키가 생기기 전이라 탭·버튼을 누르지 못하게 막는다. 화면 읽기 프로그램에는 아래 문구만 읽힌다 */}
        <div inert className={styles.home}>
          <FridgeContainer loadingOnly />
        </div>
        <p role="status" className={styles.srOnly}>
          로그인하는 중
        </p>
      </>
    );
  }

  return (
    <main className={styles.main} aria-busy="true">
      <Spinner size={48} label="로그인하는 중" />
    </main>
  );
}
