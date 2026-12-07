"use client";

import { useCallback, useEffect, useRef, useState } from "react";

import { ApiError } from "@/lib/api/errors";
import { createApiFetch, TIMEOUT_MS } from "@/lib/api/fetch";
import { env } from "@/lib/env";

import type { RecipeStep } from "../_lib/recipe";

const speechFetch = createApiFetch(TIMEOUT_MS.default);

/** 음성 합성·재생과 기기 음성 폴백까지 모두 실패했을 때 화면 토스트에 보여 줄 전용 문구 */
export const SPEECH_ERROR_MESSAGE = "음성을 불러오지 못했어요";

/**
 * iOS Safari 자동재생 제한 해제용 1프레임 무음 WAV(44.1kHz 16-bit 모노).
 * 비동기 fetch 뒤 audio.play()가 사용자 제스처 밖으로 차단(NotAllowedError)되지 않도록
 * 탭 핸들러 동기 구간에서 같은 Audio 인스턴스로 무음을 한 번 재생해 잠금을 푼다.
 */
const SILENT_WAV_DATA_URI =
  "data:audio/wav;base64,UklGRigAAABXQVZFZm10IBIAAAABAAEARKwAAIhYAQACABAAAABkYXRhAgAAAAEA";

function cancelDeviceSpeech() {
  if (typeof window !== "undefined" && "speechSynthesis" in window) {
    window.speechSynthesis.cancel();
  }
}

function canUseDeviceSpeech(): boolean {
  return (
    typeof window !== "undefined" &&
    "speechSynthesis" in window &&
    typeof SpeechSynthesisUtterance !== "undefined"
  );
}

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
 * 만드는 방법 읽어 주기(Typecast TTS API 연동 + 브라우저 기기 음성 폴백).
 * "재생하기" 또는 개별 단계를 누르면 해당 단계부터 끝까지 차례로 MP3를 재생하고,
 * 재생 중에 다음 단계를 미리 받아(prefetch) 전환 지연을 줄인다.
 * Typecast 호출·재생이 실패하면(키 미등록·크레딧 소진·네트워크 오류 등) 그 단계부터
 * 브라우저 기기 음성(speechSynthesis)으로 이어서 읽는다.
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
  const audioUnlockedRef = useRef(false);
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
    cancelDeviceSpeech();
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
        cancelDeviceSpeech();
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

      // iOS Safari 자동재생 제한 대응: 탭 핸들러 동기 구간에서 Audio 인스턴스를 만들고 무음 재생으로 잠금을 푼다
      if (!audioRef.current) {
        audioRef.current = new Audio();
      }
      const audio = audioRef.current;
      if (!audioUnlockedRef.current) {
        audio.src = SILENT_WAV_DATA_URI;
        void audio
          .play()
          .then(() => {
            audioUnlockedRef.current = true;
            if (audio.src === SILENT_WAV_DATA_URI) {
              audio.pause();
            }
          })
          .catch(() => {});
      }

      const failPlayback = (error: unknown) => {
        if (sessionRef.current !== session) return;
        isSpeakingRef.current = false;
        setPlayingStepNo(null);
        onErrorRef.current?.(error);
      };

      // Typecast가 실패하면 해당 단계부터 끝까지 브라우저 기기 음성(speechSynthesis)으로 이어서 읽는다
      const speakWithDeviceSpeech = (index: number, originalError: unknown): boolean => {
        if (!canUseDeviceSpeech()) return false;
        controller.abort();
        audio.onended = null;
        audio.onerror = null;
        audio.pause();
        cancelDeviceSpeech();

        const speakStep = (stepIndex: number) => {
          if (sessionRef.current !== session) return;
          const targetStep = steps[stepIndex];
          if (!targetStep) {
            isSpeakingRef.current = false;
            setPlayingStepNo(null);
            return;
          }

          setPlayingStepNo(targetStep.stepNo);
          const utterance = new SpeechSynthesisUtterance(targetStep.content);
          utterance.lang = "ko-KR";
          utterance.onend = () => {
            if (sessionRef.current !== session) return;
            speakStep(stepIndex + 1);
          };
          utterance.onerror = (event) => {
            if (sessionRef.current !== session) return;
            if (event.error === "canceled" || event.error === "interrupted") return;
            failPlayback(originalError);
          };
          window.speechSynthesis.speak(utterance);
        };

        speakStep(index);
        return true;
      };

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
            const playbackError = new Error("오디오를 재생하지 못했어요.");
            if (!speakWithDeviceSpeech(index, playbackError)) {
              failPlayback(playbackError);
            }
          };
          await audio.play();
          audioUnlockedRef.current = true;
        } catch (error) {
          if (sessionRef.current !== session) return;
          if (error instanceof DOMException && error.name === "AbortError") return;
          if (!speakWithDeviceSpeech(index, error)) {
            failPlayback(error);
          }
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
