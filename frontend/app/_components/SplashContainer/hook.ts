import { useEffect } from "react";
import { useRouter } from "next/navigation";

import { fetchSplashNextPath } from "./api";

/** 원이 화면을 다 덮고(1.8초) 식재료가 떠오른 뒤(약 2.6초) 둥둥 떠 있는 모습을 잠깐 보여 주고 넘어간다.
 *  움직임 줄이기 설정이면 처음부터 end 장면이라 짧게 머문다 */
const SPLASH_MS = 3000;
const SPLASH_REDUCED_MS = 600;

/** 미리보기에서 멈춰 볼 장면. start=피그마 스플래쉬 start, end=스플래쉬 end */
export type SplashPhase = "start" | "end";

export type SplashContainerOptions = {
  /** 애니메이션 없이 이 장면에 멈춘다. 미리보기용 */
  stillPhase?: SplashPhase;
  /** true면 애니메이션 뒤 로그인 여부를 확인해 다음 화면으로 간다. 실제 라우트(/)만 켜고, 미리보기는 머문다 */
  live?: boolean;
};

/** live면 애니메이션이 끝난 뒤 로그인 여부를 확인해 로그인·온보딩·냉장고로 바꿔 간다(replace) */
export function useSplashRedirect({ stillPhase, live = false }: SplashContainerOptions) {
  const router = useRouter();

  useEffect(() => {
    if (!live || stillPhase) return;
    let cancelled = false;
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const wait = new Promise((resolve) =>
      setTimeout(resolve, reduced ? SPLASH_REDUCED_MS : SPLASH_MS),
    );
    void Promise.all([fetchSplashNextPath(), wait]).then(([path]) => {
      if (!cancelled) router.replace(path);
    });
    return () => {
      cancelled = true;
    };
  }, [live, stillPhase, router]);
}
