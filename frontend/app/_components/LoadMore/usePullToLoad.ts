"use client";

import { useEffect, useRef } from "react";

/** 손가락을 끝까지 올렸을 때 화면이 최대로 올라가는 거리(px). 멀리 당길수록 덜 따라온다 */
const PULL_MAX = 80;
/** 이만큼(px) 올라간 뒤 손을 떼면 다음 목록을 부른다 */
const PULL_TRIGGER = 48;
/** 손을 떼면 제자리로 돌아오는 시간(ms). CSS의 되돌아오기 transition과 같다 */
const RELEASE_MS = 420;
const RELEASE_TRANSITION = `transform ${RELEASE_MS}ms cubic-bezier(0.34, 1.56, 0.64, 1)`;

/** 당긴 거리를 고무줄처럼 줄인다. 처음에는 거의 그대로, 멀리 당길수록 PULL_MAX에 천천히 다가간다 */
function damp(distance: number) {
  return PULL_MAX * (1 - Math.exp(-distance / (PULL_MAX * 2)));
}

/**
 * 문서(window)가 실제로 스크롤되는지.
 * 어드민은 AdminLayout의 OverlayScroll(fixed) 안에서 스크롤되고 문서는 움직이지 않는다.
 * 그때는 scrollY가 0이라 "맨 아래"로 보이므로, 당기기를 켜면 목록 중간을 밀 때마다 main이 따라 올라간다.
 */
function documentScrolls() {
  return document.documentElement.scrollHeight > window.innerHeight;
}

/** 문서 스크롤이 맨 아래인지. Lenis가 문서(window)를 움직이므로 window 기준으로 잰다 */
function isAtPageEnd() {
  if (!documentScrolls()) return false;
  return window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 2;
}

type UsePullToLoadOptions = {
  /** 목록 끝 요소(LoadMore). 이 요소가 든 main(없으면 부모)을 손가락을 따라 올린다 */
  node: Element | null;
  /** false면 당기기를 받지 않는다(다음 목록 없음·자동 아님 등) */
  enabled: boolean;
  /** 충분히 당긴 뒤 손을 뗐을 때 */
  onPull: () => void;
};

/**
 * 목록 끝에서 더 당기는 탄력 효과(모바일 앱의 바운스와 비슷하게).
 * Lenis가 터치 스크롤을 맡아 브라우저 기본 바운스가 없어서 직접 그린다(lib/smooth-scroll, syncTouch).
 * 문서가 스크롤되고 맨 아래일 때 손가락을 위로 밀면 화면 내용(main)이 저항을 받으며 따라 올라오고, node의 --pull-progress(0~1)가
 * 당긴 정도를 알려 준다(스피너가 커지며 나타남). 손을 떼면 살짝 튕기며 제자리로 돌아오고, 충분히 당겼으면 onPull을 부른다.
 * 터치만 받는다(마우스 휠은 그대로). 움직임 줄이기 설정이면 아무것도 하지 않는다.
 * 터치 리스너는 passive라 Lenis의 스크롤을 막지 않는다.
 */
export function usePullToLoad({ node, enabled, onPull }: UsePullToLoadOptions) {
  // 리스너를 다시 붙이지 않고 최신 콜백을 부른다
  const onPullRef = useRef(onPull);
  useEffect(() => {
    onPullRef.current = onPull;
  }, [onPull]);

  useEffect(() => {
    if (!node || !enabled) return;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const target =
      node.closest("main") ??
      (node.parentElement instanceof HTMLElement ? node.parentElement : null);
    if (!(node instanceof HTMLElement) || !target) return;

    let baseY: number | null = null;
    let pulled = 0;
    let releaseTimer: number | undefined;

    const paint = (distance: number) => {
      pulled = distance;
      target.style.transform = distance > 0 ? `translateY(${-distance}px)` : "";
      node.style.setProperty("--pull-progress", String(Math.min(distance / PULL_TRIGGER, 1)));
    };

    const reset = (animate: boolean) => {
      baseY = null;
      window.clearTimeout(releaseTimer);
      if (animate && pulled > 0) {
        target.style.transition = RELEASE_TRANSITION;
        releaseTimer = window.setTimeout(() => {
          target.style.transition = "";
          target.style.willChange = "";
        }, RELEASE_MS);
      } else {
        target.style.transition = "";
        target.style.willChange = "";
      }
      paint(0);
    };

    const onTouchStart = (event: TouchEvent) => {
      if (event.touches.length !== 1) return;
      window.clearTimeout(releaseTimer);
      target.style.transition = "";
      baseY = null;
    };

    const onTouchMove = (event: TouchEvent) => {
      const touch = event.touches[0];
      if (event.touches.length !== 1 || !touch) return;
      // 맨 아래에 닿은 순간의 손가락 위치부터 센다(같은 손짓으로 내려오다 끝에 닿아도 이어서 당겨진다)
      if (baseY === null) {
        if (!isAtPageEnd()) return;
        baseY = touch.clientY;
        target.style.willChange = "transform";
      }
      const distance = baseY - touch.clientY;
      if (distance <= 0) {
        // 다시 아래로 내리면 당기기를 그만두고 보통 스크롤로 돌아간다
        reset(false);
        return;
      }
      paint(damp(distance));
    };

    const onTouchEnd = () => {
      if (baseY === null) return;
      const shouldLoad = pulled >= PULL_TRIGGER;
      reset(true);
      if (shouldLoad) onPullRef.current();
    };

    window.addEventListener("touchstart", onTouchStart, { passive: true });
    window.addEventListener("touchmove", onTouchMove, { passive: true });
    window.addEventListener("touchend", onTouchEnd, { passive: true });
    window.addEventListener("touchcancel", onTouchEnd, { passive: true });
    return () => {
      window.removeEventListener("touchstart", onTouchStart);
      window.removeEventListener("touchmove", onTouchMove);
      window.removeEventListener("touchend", onTouchEnd);
      window.removeEventListener("touchcancel", onTouchEnd);
      window.clearTimeout(releaseTimer);
      target.style.transform = "";
      target.style.transition = "";
      target.style.willChange = "";
      node.style.removeProperty("--pull-progress");
    };
  }, [node, enabled]);
}
