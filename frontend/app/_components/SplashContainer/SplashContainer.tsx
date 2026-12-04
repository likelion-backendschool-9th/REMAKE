"use client";

import { useEffect } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { api, createApiFetch, isApiError, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import { HOME_PATH, LOGIN_PATH, loginUrl, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { clearSessionBestEffort } from "@/lib/auth/logout";

import styles from "./SplashContainer.module.css";

/** 미리보기에서 멈춰 볼 장면. start=피그마 스플래쉬 start, end=스플래쉬 end */
export type SplashPhase = "start" | "end";

type SplashContainerProps = {
  /** 애니메이션 없이 이 장면에 멈춘다. 미리보기용 */
  stillPhase?: SplashPhase;
  /** true면 애니메이션 뒤 로그인 여부를 확인해 다음 화면으로 간다. 실제 라우트(/)만 켜고, 미리보기는 머문다 */
  live?: boolean;
};

/** 원이 화면을 다 덮는 1.8초 뒤 잠깐 머물렀다가 넘어간다. 움직임 줄이기 설정이면 처음부터 end 장면이라 짧게 머문다 */
const SPLASH_MS = 2000;
const SPLASH_REDUCED_MS = 600;

/** 로그인 여부(API 5 프로필)로 다음 화면을 정한다. 로그인 쿠키는 HttpOnly라 화면에서 읽지 못한다 */
async function nextPath(): Promise<string> {
  try {
    // 정지 안내는 이 화면이 직접 보낸다. 공통 authFailureHandler는 /user·/admin만 옮겨서 겹치지 않게 끈다
    const profile = unwrap(
      await api.GET("/api/v1/user/profile", {
        fetch: createApiFetch(TIMEOUT_MS.default, { reportAuthFailure: false }),
      }),
    );
    return profile.onboardingCompleted ? HOME_PATH : ONBOARDING_PATH;
  } catch (error) {
    // 계정 정지(#548, AccountBanFilter 등): 쿠키를 지우고 로그인 화면에 정지 안내
    if (isApiError(error) && error.code === "ACCOUNT_SUSPENDED") {
      await clearSessionBestEffort();
      return loginUrl(null, { suspended: true });
    }
    // 로그인 없음·만료(refresh 실패)·네트워크 오류 모두 로그인 화면에서 다시 시작한다
    return LOGIN_PATH;
  }
}

/**
 * 스플래시(/). 피그마 스플래쉬 start(5782-4629) → end(5782-4666)를 이어 움직인다.
 * 파란 바탕 가운데 흰 원 안에 로고 그림 → 흰 원이 커져 화면을 덮고, 아래 "리메이크"·슬로건이 흰 글자에서 진한 글자로
 * 바뀐다(0.8초 뒤 시작해 1.8초에 원이 다 덮음). 슬로건 끝 "!"는 피그마 start에는 없지만 처음부터 보인다(사용자 결정). 움직임 줄이기 설정이면 처음부터 end 장면.
 * live면 애니메이션이 끝난 뒤 로그인 여부를 확인해 로그인(/public/auth/login)·온보딩·냉장고(/user/fridge/ingredients)로 이동한다.
 */
export function SplashContainer({ stillPhase, live = false }: SplashContainerProps) {
  const router = useRouter();

  useEffect(() => {
    if (!live || stillPhase) return;
    let cancelled = false;
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const wait = new Promise((resolve) =>
      setTimeout(resolve, reduced ? SPLASH_REDUCED_MS : SPLASH_MS),
    );
    void Promise.all([nextPath(), wait]).then(([path]) => {
      if (!cancelled) router.replace(path);
    });
    return () => {
      cancelled = true;
    };
  }, [live, stillPhase, router]);

  return (
    <main className={styles.splash} data-phase={stillPhase ?? "play"}>
      <div className={styles.circle} aria-hidden="true" />
      <Image
        src="/images/logo-mark.png"
        alt=""
        width={216}
        height={128}
        priority
        className={styles.mark}
      />
      <div className={styles.brand}>
        <h1 className={styles.name}>리메이크</h1>
        <p className={styles.slogan}>당신에게 딱 맞춘 AI 식생활 비서!</p>
      </div>
    </main>
  );
}
