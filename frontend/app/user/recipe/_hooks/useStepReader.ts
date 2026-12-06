"use client";

import { useCallback, useEffect, useRef, useState } from "react";

import { ApiError } from "@/lib/api/errors";
import { createApiFetch, TIMEOUT_MS } from "@/lib/api/fetch";
import { env } from "@/lib/env";

import type { RecipeStep } from "../_lib/recipe";

const speechFetch = createApiFetch(TIMEOUT_MS.default);

type StepReaderOptions = {
  /** 레시피 id. live일 때 Typecast 음성 API(/api/v1/user/recipes/{id}/steps/{stepNo}/speech)에 쓴다 */
  recipeId?: number | null;
  /** true면 서버 TTS API로 MP3를 받아 재생한다. false(미리보기)는 네트워크 요청을 보내지 않는다 */
  live?: boolean;
  /** 미리보기에서 재생 중 모양을 그릴 때만 넘긴다(소리는 내지 않음) */
  initialStepNo?: number;
  /** 음성 합성·재생 실패 시 호출한다(사용자가 중단한 AbortError는 제외) */
  onError?: (error: unknown) => void;
};

async function parseErrorResponse(response: Response): Promise<ApiError> {
  try {
    const body: unknown = await response.json();
    if (
      typeof body === "object" &&
      body !== null &&
      "code" in body &&
      typeof body.code === "string"
    ) {
      const message =
        "message" in body && typeof body.message === "string" ? body.message : undefined;
      return new ApiError({ code: body.code, status: response.status, message });
    }
  } catch {
    // 본문이 JSON이 아님
  }
  return new ApiError({ code: "AI_UPSTREAM_ERROR", status: response.status });
}

/**
 * 만드는 방법 읽어 주기(Typecast TTS API 연동).
 * "재생하기" 또는 개별 단계를 누르면 해당 단계부터 끝까지 차례로 MP3를 재생하고,
 * 재생 중에 다음 단계를 미리 받아(prefetch) 전환 지연을 줄인다.
 * 화면을 떠나거나 숨겨지면 재생과 진행 중인 요청을 즉시 멈춘다.
 */
export function useStepReader(
  steps: readonly RecipeStep[] | undefined,
  options: StepReaderOptions = {},
) {
  const { recipeId = null, live = false, initialStepNo, onError } = options;
  const [playingStepNo, setPlayingStepNo] = useState<number | null>(initialStepNo ?? null);

  const onErrorRef = useRef(onError);
  useEffect(() => {
    onErrorRef.current = onError;
  }, [onError]);

  /** 재생 세션 번호. 중단·새 재생·이탈 시 번호를 올려 이전 비동기 응답을 무시한다 */
  const sessionRef = useRef(0);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  const cacheRef = useRef<Map<number, string>>(new Map());
  const inflightRef = useRef<Map<number, Promise<string>>>(new Map());
  const isSpeakingRef = useRef(false);

  const clearCache = useCallback(() => {
    for (const url of cacheRef.current.values()) {
      URL.revokeObjectURL(url);
    }
    cacheRef.current.clear();
    inflightRef.current.clear();
  }, []);

  const stop = useCallback(() => {
    sessionRef.current += 1;
    isSpeakingRef.current = false;
    abortControllerRef.current?.abort();
    abortControllerRef.current = null;
    const audio = audioRef.current;
    if (audio) {
      audio.onended = null;
      audio.onerror = null;
      audio.pause();
      audio.removeAttribute("src");
      audio.load();
    }
    setPlayingStepNo(null);
  }, []);

  // 레시피가 바뀌면 재생을 멈추고 이전 레시피의 오디오 캐시를 정리한다
  useEffect(() => {
    return () => {
      if (isSpeakingRef.current) {
        sessionRef.current += 1;
        isSpeakingRef.current = false;
        abortControllerRef.current?.abort();
        abortControllerRef.current = null;
        const audio = audioRef.current;
        if (audio) {
          audio.onended = null;
          audio.onerror = null;
          audio.pause();
          audio.removeAttribute("src");
        }
        setPlayingStepNo(null);
      }
      clearCache();
    };
  }, [recipeId, clearCache]);

  const fetchStepAudioUrl = useCallback(
    (targetRecipeId: number, stepNo: number, signal: AbortSignal): Promise<string> => {
      const cached = cacheRef.current.get(stepNo);
      if (cached) return Promise.resolve(cached);

      const pending = inflightRef.current.get(stepNo);
      if (pending) return pending;

      const url = `${env.apiBaseUrl}/api/v1/user/recipes/${targetRecipeId}/steps/${stepNo}/speech`;
      const request = new Request(url, {
        method: "GET",
        credentials: "include",
        headers: { Accept: "audio/mpeg" },
        signal,
      });

      const promise = speechFetch(request)
        .then(async (response) => {
          if (!response.ok) throw await parseErrorResponse(response);
          const blob = await response.blob();
          const objectUrl = URL.createObjectURL(blob);
          cacheRef.current.set(stepNo, objectUrl);
          return objectUrl;
        })
        .finally(() => {
          inflightRef.current.delete(stepNo);
        });

      inflightRef.current.set(stepNo, promise);
      return promise;
    },
    [],
  );

  const startFromIndex = useCallback(
    (startIndex: number): boolean => {
      if (!steps?.length || startIndex < 0 || startIndex >= steps.length) return false;

      // 미리보기(!live)에서는 네트워크 요청 없이 재생 중 상태 표시만 전환한다
      if (!live || recipeId === null) {
        setPlayingStepNo(steps[startIndex].stepNo);
        return true;
      }

      stop();
      const session = sessionRef.current + 1;
      sessionRef.current = session;
      isSpeakingRef.current = true;

      const controller = new AbortController();
      abortControllerRef.current = controller;

      // 모바일 브라우저 자동재생 정책 대응: 클릭 제스처 동기 흐름에서 Audio 인스턴스를 준비한다
      if (!audioRef.current) {
        audioRef.current = new Audio();
      }
      const audio = audioRef.current;

      const playStep = async (index: number) => {
        if (sessionRef.current !== session) return;
        const step = steps[index];
        if (!step) {
          isSpeakingRef.current = false;
          setPlayingStepNo(null);
          return;
        }

        setPlayingStepNo(step.stepNo);

        try {
          const objectUrl = await fetchStepAudioUrl(recipeId, step.stepNo, controller.signal);
          if (sessionRef.current !== session) return;

          // 다음 단계가 있으면 재생과 동시에 미리 받아 단계 전환 지연을 줄인다
          const nextStep = steps[index + 1];
          if (nextStep) {
            void fetchStepAudioUrl(recipeId, nextStep.stepNo, controller.signal).catch(() => {});
          }

          audio.src = objectUrl;
          audio.onended = () => {
            if (sessionRef.current !== session) return;
            void playStep(index + 1);
          };
          audio.onerror = () => {
            if (sessionRef.current !== session) return;
            isSpeakingRef.current = false;
            setPlayingStepNo(null);
            onErrorRef.current?.(new Error("오디오를 재생하지 못했어요."));
          };
          await audio.play();
        } catch (error) {
          if (sessionRef.current !== session) return;
          if (error instanceof DOMException && error.name === "AbortError") return;
          isSpeakingRef.current = false;
          setPlayingStepNo(null);
          onErrorRef.current?.(error);
        }
      };

      void playStep(startIndex);
      return true;
    },
    [steps, live, recipeId, stop, fetchStepAudioUrl],
  );

  const play = useCallback((): boolean => startFromIndex(0), [startFromIndex]);

  const playFrom = useCallback(
    (stepNo: number): boolean => {
      if (!steps?.length) return false;
      const index = steps.findIndex((step) => step.stepNo === stepNo);
      if (index === -1) return false;
      return startFromIndex(index);
    },
    [steps, startFromIndex],
  );

  return { playingStepNo, play, playFrom, stop };
}
