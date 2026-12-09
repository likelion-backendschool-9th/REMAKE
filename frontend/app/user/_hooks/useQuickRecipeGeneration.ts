"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { track, trackErrorShown } from "@/lib/events";
import { pushForward } from "@/lib/nav-transition";
import { useProfileQuery } from "@/lib/queries/profile";
import { useGenerateRecipeMutation } from "@/lib/queries/recipes";

import { markRecipeQuotaNotice, recipeResultPath } from "../_lib/recipe-generation";

type QuickRecipeGenerationOptions = {
  /** false면 요청을 보내지 않는다(미리보기 app/dev). 프로필(API 5)도 부르지 않는다 */
  enabled: boolean;
  /** 생성이 실패했을 때. 화면이 토스트를 띄운다(error_shown은 여기서 보낸다) */
  onError?: (error: unknown) => void;
};

/**
 * 빠른 레시피 생성(API 28, mode QUICK). 레시피 홈(p4.1)의 "빠른 레시피 생성" 카드와 빠른 사용 버튼의 "레시피"가 같이 쓴다.
 * 성공하면 결과 화면(p4.1.3)으로 가고, 거기서 남은 횟수를 한 번 알린다. 실패하면 status가 "error"가 된다.
 * leave()로 생성 화면에서 나오면 진행 중인 요청을 취소하고 바로 다시 시도할 수 있게 둔다. 화면이 사라지거나 숨겨져도 취소한다.
 */
export function useQuickRecipeGeneration({ enabled, onError }: QuickRecipeGenerationOptions) {
  const router = useRouter();
  const [error, setError] = useState<unknown>(null);
  /** 현재 화면에서 기다리고 있는 생성 요청이 있는지(이탈하면 바로 false로 풀어 즉시 재시도 가능) */
  const [isGenerating, setIsGenerating] = useState(false);
  const mountedRef = useRef(false);
  /** 같은 렌더 틱 중복 클릭 방지용 활성 요청 플래그 */
  const activeRef = useRef(false);
  /** 생성 요청 번호. 뒤로 가기·재시도로 번호가 바뀐 옛 요청의 응답은 무시한다 */
  const attemptRef = useRef(0);
  /** 진행 중인 AI 요청 취소용 컨트롤러 */
  const abortControllerRef = useRef<AbortController | null>(null);
  const onErrorRef = useRef(onError);

  useEffect(() => {
    onErrorRef.current = onError;
  });

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      attemptRef.current += 1;
      abortControllerRef.current?.abort();
      abortControllerRef.current = null;
      activeRef.current = false;
    };
  }, []);

  // E39에 필요한 가구원 수·재료 보충 설정(API 5). 아직 못 불렀으면 1·false
  const { data: profile } = useProfileQuery({ enabled });
  const generateMutation = useGenerateRecipeMutation();

  const start = () => {
    if (!enabled || activeRef.current) return;
    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;
    attemptRef.current += 1;
    const attempt = attemptRef.current;
    activeRef.current = true;
    setIsGenerating(true);
    setError(null);

    track("recipe_generate_started", {
      recipe_mode: "quick",
      servings: profile?.householdSize ?? 1,
      option_count: 0,
      supplement_enabled: profile?.recipeSupplementEnabled ?? false,
    });
    generateMutation.mutate(
      { body: { mode: "QUICK" }, signal: controller.signal },
      {
        onSuccess: (data) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          // 결과 화면에서 남은 횟수 토스트(0회면 스낵바)를 한 번 띄운다
          markRecipeQuotaNotice(data.id);
          pushForward(router, recipeResultPath(data.id));
        },
        onError: (generationError) => {
          if (!mountedRef.current || attemptRef.current !== attempt) return;
          abortControllerRef.current = null;
          activeRef.current = false;
          setIsGenerating(false);
          setError(generationError);
          trackErrorShown(generationError);
          onErrorRef.current?.(generationError);
        },
      },
    );
  };

  const leave = () => {
    attemptRef.current += 1;
    abortControllerRef.current?.abort();
    abortControllerRef.current = null;
    activeRef.current = false;
    generateMutation.reset();
    setIsGenerating(false);
    setError(null);
  };

  const status: "idle" | "loading" | "error" = isGenerating
    ? "loading"
    : error !== null
      ? "error"
      : "idle";

  return {
    /** idle: 원래 화면, loading: 생성 중 화면, error: 실패·횟수 소진 화면(RecipeGenerationStatus) */
    status,
    error,
    /** 생성을 요청한다. 이미 요청 중이면 무시한다 */
    start,
    /** 생성 중·실패 화면에서 원래 화면으로 돌아간다 */
    leave,
    /** 프리미엄 구독 중인지(API 5 plan). 횟수 소진 화면의 구독 안내를 가른다 */
    isPremium: profile?.plan === "PREMIUM",
  };
}
