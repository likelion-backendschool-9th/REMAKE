"use client";

import { type CSSProperties, useEffect } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { api, createApiFetch, isApiError, TIMEOUT_MS, unwrap } from "@/lib/api/client";
import { HOME_PATH, loginUrl, ONBOARDING_PATH } from "@/lib/auth/login-redirect";
import { clearSessionBestEffort } from "@/lib/auth/logout";
import { setOnboardedLogin } from "@/lib/auth/onboarded-login";
import { TEST_PATH } from "@/lib/test-session";

import styles from "./SplashContainer.module.css";

/** 미리보기에서 멈춰 볼 장면. start=피그마 스플래쉬 start, end=스플래쉬 end */
export type SplashPhase = "start" | "end";

type SplashContainerProps = {
  /** 애니메이션 없이 이 장면에 멈춘다. 미리보기용 */
  stillPhase?: SplashPhase;
  /** true면 애니메이션 뒤 로그인 여부를 확인해 다음 화면으로 간다. 실제 라우트(/)만 켜고, 미리보기는 머문다 */
  live?: boolean;
};

/** 원이 화면을 다 덮고(1.8초) 식재료가 떠오른 뒤(약 2.6초) 둥둥 떠 있는 모습을 잠깐 보여 주고 넘어간다.
 *  움직임 줄이기 설정이면 처음부터 end 장면이라 짧게 머문다 */
const SPLASH_MS = 3000;
const SPLASH_REDUCED_MS = 600;

type Food = {
  name: string;
  /** 이미지 한 변(px). 피그마 이미지 크기 */
  size: number;
  /** 가운데가 붙는 쪽 가장자리. 화면이 넓어져도 피그마처럼 가장자리에 걸치게 한다 */
  side: "left" | "right";
  /** 붙는 쪽 가장자리에서 가운데까지(px, 360 너비 기준) */
  x: number;
  /** 위에서 가운데까지(화면 높이 %, 800 높이 기준) */
  y: number;
  /** 피그마 회전·뒤집기 */
  transform: string;
  opacity?: number;
  /** 둥둥: 한 번 오가는 시간(초)·어긋나게 시작할 시점(초)·움직이는 거리(px)·기울기(deg) */
  float: { duration: number; delay: number; dx: number; dy: number; tilt: number };
};

/** 피그마 스플래쉬 end(6375-6663) "이미지" 묶음. 피그마 레이어 순서(아래부터)대로 둔다 */
const FOODS: Food[] = [
  {
    name: "ice",
    size: 380,
    side: "right",
    x: -4.7,
    y: 9.05,
    transform: "rotate(-32.91deg)",
    float: { duration: 6.4, delay: -1.6, dx: 4, dy: -12, tilt: 3 },
  },
  {
    name: "ice",
    size: 140,
    side: "right",
    x: 85.3,
    y: 70.22,
    transform: "rotate(-75.17deg)",
    opacity: 0.32,
    float: { duration: 5, delay: -3.1, dx: 3, dy: -9, tilt: 6 },
  },
  {
    name: "banana",
    size: 271,
    side: "left",
    x: 43.5,
    y: 92.81,
    transform: "scaleX(-1)",
    float: { duration: 6.8, delay: -0.4, dx: 4, dy: -10, tilt: 3 },
  },
  {
    name: "lemon",
    size: 204,
    side: "right",
    x: -20.5,
    y: 62.07,
    transform: "rotate(-72.19deg)",
    float: { duration: 5.8, delay: -2.4, dx: -4, dy: -12, tilt: -4 },
  },
  {
    name: "apple",
    size: 46.6,
    side: "left",
    x: 119,
    y: 65.5,
    transform: "rotate(-31.23deg)",
    opacity: 0.3,
    float: { duration: 4.4, delay: -1.1, dx: 2, dy: -7, tilt: 8 },
  },
  {
    name: "apple",
    size: 154,
    side: "left",
    x: 43,
    y: 69.12,
    transform: "rotate(20.88deg)",
    float: { duration: 5.6, delay: -3.8, dx: 3, dy: -11, tilt: -3 },
  },
  {
    name: "chili-pepper",
    size: 23,
    side: "left",
    x: 12.9,
    y: 14.24,
    transform: "rotate(22.25deg)",
    opacity: 0.6,
    float: { duration: 4.6, delay: -2, dx: 2, dy: -6, tilt: 10 },
  },
  {
    name: "chili-pepper",
    size: 10,
    side: "left",
    x: 21.1,
    y: 13.19,
    transform: "rotate(157.75deg) scaleY(-1)",
    opacity: 0.2,
    float: { duration: 5.2, delay: -0.8, dx: -2, dy: -5, tilt: -10 },
  },
  {
    name: "broccoli",
    size: 132,
    side: "left",
    x: 64.2,
    y: 12.47,
    transform: "rotate(23.48deg)",
    float: { duration: 5.4, delay: -2.9, dx: -3, dy: -10, tilt: -4 },
  },
];

const toRem = (px: number) => `${px / 16}rem`;

function foodStyle(food: Food, index: number): CSSProperties {
  return {
    "--food-size": toRem(food.size),
    "--food-x": toRem(food.x),
    "--food-y": `${food.y}%`,
    "--food-transform": food.transform,
    "--food-opacity": food.opacity ?? 1,
    "--food-in-delay": `${1.3 + index * 0.06}s`,
    "--float-duration": `${food.float.duration}s`,
    "--float-delay": `${food.float.delay}s`,
    "--float-x": toRem(food.float.dx),
    "--float-y": toRem(food.float.dy),
    "--float-tilt": `${food.float.tilt}deg`,
  } as CSSProperties;
}

/** 로그인이 안 된 사람의 첫 화면. 2차 사용성 테스트 동안만 /test(#637), 원래는 LOGIN_PATH */
const LOGGED_OUT_PATH = TEST_PATH;

/** 로그인 여부(API 5 프로필)로 다음 화면을 정한다. 로그인 쿠키는 HttpOnly라 화면에서 읽지 못한다 */
async function nextPath(): Promise<string> {
  try {
    // 정지 안내는 이 화면이 직접 보낸다. 공통 authFailureHandler는 /user·/admin만 옮겨서 겹치지 않게 끈다
    const profile = unwrap(
      await api.GET("/api/v1/user/profile", {
        fetch: createApiFetch(TIMEOUT_MS.default, { reportAuthFailure: false }),
      }),
    );
    // 다음 소셜 로그인 때 기다리는 동안 냉장고 스켈레톤을 보일지 정한다(로그인이 이어진 기기도 남긴다)
    setOnboardedLogin(profile.onboardingCompleted);
    return profile.onboardingCompleted ? HOME_PATH : ONBOARDING_PATH;
  } catch (error) {
    // 계정 정지(#548, AccountBanFilter 등): 쿠키를 지우고 로그인 화면에 정지 안내
    if (isApiError(error) && error.code === "ACCOUNT_SUSPENDED") {
      await clearSessionBestEffort();
      return loginUrl(null, { suspended: true });
    }
    // 로그인 없음·만료(refresh 실패)·네트워크 오류 모두 다시 로그인해야 한다.
    // 2차 사용성 테스트 동안(#637)은 테스터가 소셜 로그인 대신 테스트 계정으로 들어오게 /test로 보낸다.
    // 테스트가 끝나면 LOGIN_PATH로 되돌린다(#379에서 /test를 지울 때 함께)
    return LOGGED_OUT_PATH;
  }
}

/**
 * 스플래시(/). 피그마 스플래쉬 start(5782-4629) → end(6375-6663)를 이어 움직인다.
 * 파란 바탕 가운데 흰 원 안에 로고 그림 → 흰 원이 커져 화면을 덮고(0.8초 뒤 시작해 1.8초에 다 덮음), 아래 "리메이크"·슬로건이
 * 흰 글자에서 진한 글자로 바뀐다 → 화면 가장자리에 식재료 그림이 떠오르고(1.3초부터) 계속 느리게 둥둥 떠다닌다.
 * 움직임 줄이기 설정이면 처음부터 end 장면이고 식재료도 멈춰 있다.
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
      <div className={styles.foods} aria-hidden="true">
        {FOODS.map((food, index) => (
          <div
            key={`${food.name}-${food.size}`}
            className={styles.food}
            data-side={food.side}
            style={foodStyle(food, index)}
          >
            <Image
              src={`/images/splash/${food.name}.webp`}
              alt=""
              width={Math.round(food.size)}
              height={Math.round(food.size)}
              loading="eager"
              className={styles.foodImage}
            />
          </div>
        ))}
      </div>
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
        <p className={styles.slogan}>당신에게 딱 맞춘 AI 냉장고 비서!</p>
      </div>
    </main>
  );
}
