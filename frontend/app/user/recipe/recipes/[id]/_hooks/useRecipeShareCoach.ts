"use client";

import { useEffect, useRef, useState, useSyncExternalStore } from "react";

import { isCoachMarkRequested, subscribeCoachMark } from "@/lib/coach-mark";
import {
  claimRecipeShareCoach,
  discardRecipeShareCoach,
  getRecipeShareCoachRequest,
  markRecipeShareCoachDisplayed,
  releaseRecipeShareCoach,
  requestRecipeShareCoach,
  subscribeRecipeShareCoach,
} from "@/lib/recipe-share-coach-mark";

type Request = NonNullable<ReturnType<typeof getRecipeShareCoachRequest>>;
type Active = { request: Request; token: symbol };

export function useRecipeShareCoach({
  viewer,
  recipeId,
  ready,
}: {
  viewer: { userId: number; provider: string } | undefined;
  recipeId: number | undefined;
  ready: boolean;
}) {
  const userId = viewer?.userId;
  const provider = viewer?.provider;
  // 생성 결과가 아니라 준비된 저장 레시피 상세에서만 요청한다.
  useEffect(() => {
    if (ready && userId !== undefined && provider && recipeId !== undefined) {
      requestRecipeShareCoach({ userId, provider }, recipeId);
    }
  }, [ready, userId, provider, recipeId]);
  const pending = useSyncExternalStore(
    subscribeRecipeShareCoach,
    getRecipeShareCoachRequest,
    () => null,
  );
  const otherCoachRequested = useSyncExternalStore(
    subscribeCoachMark,
    isCoachMarkRequested,
    () => false,
  );
  const [active, setActive] = useState<Active | null>(null);
  const runRef = useRef(0);

  useEffect(() => {
    const run = ++runRef.current;
    if (!pending || pending.userId !== userId || pending.recipeId !== recipeId) return;
    let frame = 0;
    const token = Symbol("recipe-share-coach");
    const tryOpen = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => {
        if (!ready || otherCoachRequested || document.visibilityState !== "visible") return;
        if (document.documentElement.hasAttribute("data-dialog-open")) return;
        if (claimRecipeShareCoach(pending, token)) setActive({ request: pending, token });
      });
    };
    const observer = new MutationObserver(tryOpen);
    observer.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ["data-dialog-open"],
    });
    document.addEventListener("visibilitychange", tryOpen);
    tryOpen();
    return () => {
      cancelAnimationFrame(frame);
      observer.disconnect();
      document.removeEventListener("visibilitychange", tryOpen);
      releaseRecipeShareCoach(token);
      // Strict Mode의 즉시 재실행은 살리고, 화면 이탈 뒤 다시 열기는 막는다.
      queueMicrotask(() => {
        // DOM ref가 아니라 재실행 번호이므로 정리 시점의 최신 값을 의도적으로 읽는다.
        // eslint-disable-next-line react-hooks/exhaustive-deps
        if (runRef.current === run) discardRecipeShareCoach(pending);
      });
    };
  }, [pending, userId, recipeId, ready, otherCoachRequested]);

  const isOpen =
    active !== null &&
    active.request.userId === userId &&
    active.request.recipeId === recipeId &&
    ready;
  const close = () => {
    if (active) {
      releaseRecipeShareCoach(active.token);
      discardRecipeShareCoach(active.request);
    }
    setActive(null);
  };
  const displayed = () => {
    if (active) markRecipeShareCoachDisplayed(active.request, active.token);
  };
  return { isOpen, close, displayed };
}
