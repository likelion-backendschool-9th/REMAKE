"use client";

import {
  type PointerEvent as ReactPointerEvent,
  type RefObject,
  useCallback,
  useEffect,
  useRef,
  useState,
} from "react";

/** 사진 원래 크기 1px을 화면 몇 px로 그리는지(scale)와, 무대 가운데에서 사진 가운데까지 옮긴 거리(x, y) */
export type PanZoomView = { scale: number; x: number; y: number };

type Bounds = {
  /** 무대(화면) 크기 */
  stageWidth: number;
  stageHeight: number;
  /** 사진 원래 크기 */
  naturalWidth: number;
  naturalHeight: number;
};

/** 화면 높이에 맞춘 배율(피그마 6229:5175)의 몇 배까지 키울 수 있는지 */
const MAX_ZOOM = 4;
/** + / − 버튼 한 번에 바뀌는 비율 */
export const ZOOM_STEP = 1.5;
/** 두 번 눌렀을 때 처음 배율의 몇 배로 키우는지 */
const DOUBLE_TAP_ZOOM = 2.5;
const DOUBLE_TAP_MS = 300;
const DOUBLE_TAP_SLOP = 10;

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}

/** 사진이 무대보다 크면 빈 곳이 보이지 않을 만큼만, 작으면 가운데에 두도록 위치를 묶는다 */
function clampView(view: PanZoomView, bounds: Bounds): PanZoomView {
  const maxX = Math.max(0, (bounds.naturalWidth * view.scale - bounds.stageWidth) / 2);
  const maxY = Math.max(0, (bounds.naturalHeight * view.scale - bounds.stageHeight) / 2);
  return { scale: view.scale, x: clamp(view.x, -maxX, maxX), y: clamp(view.y, -maxY, maxY) };
}

/**
 * 영수증 크게 보기의 확대·이동(#480). 스크롤바 없이 사진을 끌어 옮기고, 두 손가락·마우스 휠·버튼·두 번 누르기로 확대한다.
 * 처음에는 사진 전체가 화면에 한 번에 들어오는 배율로 보여 주고(가장 작은 배율), 사용자가 키워서 본다.
 * 가장 크게는 화면 높이에 맞춘 배율(피그마 6229:5175)의 4배다.
 * stageRef에 포인터·휠을 받을 무대를, 사진이 읽히면 onImageLoad에 원래 크기를 넘긴다.
 */
export function usePanZoom(stageRef: RefObject<HTMLElement | null>) {
  const [view, setView] = useState<PanZoomView | null>(null);
  const boundsRef = useRef<Bounds | null>(null);
  const viewRef = useRef<PanZoomView | null>(null);
  const pointersRef = useRef(new Map<number, { x: number; y: number }>());
  const pinchRef = useRef<{ distance: number; midX: number; midY: number } | null>(null);
  // 직전에 짧게 누른 곳·시각(두 번 누르기 판단)과, 지금 누른 손가락이 움직였는지
  const tapRef = useRef<{ time: number; x: number; y: number } | null>(null);
  const pressRef = useRef<{ x: number; y: number; moved: boolean } | null>(null);
  // min·max·initial = 배율 범위와 처음 배율, naturalWidth·naturalHeight = 사진 원래 크기(그릴 크기 계산용)
  const [limits, setLimits] = useState<{
    min: number;
    max: number;
    initial: number;
    naturalWidth: number;
    naturalHeight: number;
  } | null>(null);

  const apply = useCallback((next: PanZoomView) => {
    const bounds = boundsRef.current;
    if (!bounds) return;
    const clamped = clampView(next, bounds);
    viewRef.current = clamped;
    setView(clamped);
  }, []);

  const measure = useCallback(
    (naturalWidth: number, naturalHeight: number) => {
      const stage = stageRef.current;
      if (!stage || naturalWidth === 0 || naturalHeight === 0) return;
      const stageWidth = stage.clientWidth;
      const stageHeight = stage.clientHeight;
      boundsRef.current = { stageWidth, stageHeight, naturalWidth, naturalHeight };
      const fitHeight = stageHeight / naturalHeight;
      // 처음 배율 = 사진 전체가 화면에 들어오는 배율(가로·세로 중 더 작은 쪽에 맞춤)
      const initial = Math.min(stageWidth / naturalWidth, fitHeight);
      setLimits({
        min: initial,
        max: fitHeight * MAX_ZOOM,
        initial,
        naturalWidth,
        naturalHeight,
      });
      apply({ scale: initial, x: 0, y: 0 });
    },
    [apply, stageRef],
  );

  /** 무대 가운데 기준 (px, py) 지점이 손가락·커서 아래에 그대로 남도록 배율을 바꾼다 */
  const zoomAt = useCallback(
    (nextScale: number, px: number, py: number) => {
      const current = viewRef.current;
      if (!current || !limits) return;
      const scale = clamp(nextScale, limits.min, limits.max);
      const ratio = scale / current.scale;
      apply({ scale, x: px - (px - current.x) * ratio, y: py - (py - current.y) * ratio });
    },
    [apply, limits],
  );

  /** 화면 좌표 → 무대 가운데 기준 좌표 */
  const toStage = useCallback(
    (clientX: number, clientY: number) => {
      const rect = stageRef.current?.getBoundingClientRect();
      if (!rect) return { x: 0, y: 0 };
      return { x: clientX - rect.left - rect.width / 2, y: clientY - rect.top - rect.height / 2 };
    },
    [stageRef],
  );

  const zoomBy = useCallback(
    (factor: number) => {
      const current = viewRef.current;
      if (current) zoomAt(current.scale * factor, 0, 0);
    },
    [zoomAt],
  );

  const reset = useCallback(() => {
    if (limits) apply({ scale: limits.initial, x: 0, y: 0 });
  }, [apply, limits]);

  // 휠은 기본 동작(뒤 화면 스크롤)을 막아야 해서 passive가 아닌 리스너로 단다
  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const point = toStage(event.clientX, event.clientY);
      const current = viewRef.current;
      if (current) zoomAt(current.scale * Math.exp(-event.deltaY * 0.0015), point.x, point.y);
    };
    stage.addEventListener("wheel", onWheel, { passive: false });
    return () => stage.removeEventListener("wheel", onWheel);
  }, [stageRef, toStage, zoomAt]);

  // 화면 크기가 바뀌면(회전, 창 크기) 처음 배율부터 다시 잡는다
  useEffect(() => {
    const onResize = () => {
      const bounds = boundsRef.current;
      if (bounds) measure(bounds.naturalWidth, bounds.naturalHeight);
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, [measure]);

  const pinchState = () => {
    const [a, b] = [...pointersRef.current.values()];
    return {
      distance: Math.hypot(a.x - b.x, a.y - b.y),
      midX: (a.x + b.x) / 2,
      midY: (a.y + b.y) / 2,
    };
  };

  const handlers = {
    onPointerDown: (event: ReactPointerEvent) => {
      event.currentTarget.setPointerCapture(event.pointerId);
      pointersRef.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
      if (pointersRef.current.size === 1) {
        pressRef.current = { x: event.clientX, y: event.clientY, moved: false };
      }
      if (pointersRef.current.size === 2) {
        pressRef.current = null;
        pinchRef.current = pinchState();
        tapRef.current = null;
      }
    },
    onPointerMove: (event: ReactPointerEvent) => {
      const previous = pointersRef.current.get(event.pointerId);
      const current = viewRef.current;
      if (!previous || !current) return;
      pointersRef.current.set(event.pointerId, { x: event.clientX, y: event.clientY });
      if (pointersRef.current.size >= 2 && pinchRef.current) {
        const next = pinchState();
        const point = toStage(next.midX, next.midY);
        const ratio = next.distance / pinchRef.current.distance;
        const panned = {
          scale: current.scale,
          x: current.x + next.midX - pinchRef.current.midX,
          y: current.y + next.midY - pinchRef.current.midY,
        };
        viewRef.current = panned;
        zoomAt(current.scale * ratio, point.x, point.y);
        pinchRef.current = next;
        return;
      }
      const dx = event.clientX - previous.x;
      const dy = event.clientY - previous.y;
      const press = pressRef.current;
      if (press && Math.hypot(event.clientX - press.x, event.clientY - press.y) > DOUBLE_TAP_SLOP) {
        press.moved = true;
      }
      apply({ scale: current.scale, x: current.x + dx, y: current.y + dy });
    },
    onPointerUp: (event: ReactPointerEvent) => {
      const wasSingle = pointersRef.current.size === 1;
      pointersRef.current.delete(event.pointerId);
      if (pointersRef.current.size < 2) pinchRef.current = null;
      const press = pressRef.current;
      pressRef.current = null;
      if (!wasSingle || !press || press.moved) {
        tapRef.current = null;
        return;
      }
      // 두 번 누르기: 처음 배율이면 그 지점을 키우고, 아니면 처음 배율로 돌아간다
      const now = performance.now();
      const last = tapRef.current;
      if (
        last &&
        now - last.time < DOUBLE_TAP_MS &&
        Math.hypot(event.clientX - last.x, event.clientY - last.y) < DOUBLE_TAP_SLOP
      ) {
        tapRef.current = null;
        const current = viewRef.current;
        if (!current || !limits) return;
        if (current.scale > limits.initial * 1.05) {
          reset();
        } else {
          const point = toStage(event.clientX, event.clientY);
          zoomAt(limits.initial * DOUBLE_TAP_ZOOM, point.x, point.y);
        }
        return;
      }
      tapRef.current = { time: now, x: event.clientX, y: event.clientY };
    },
    onPointerCancel: (event: ReactPointerEvent) => {
      pointersRef.current.delete(event.pointerId);
      if (pointersRef.current.size < 2) pinchRef.current = null;
    },
  };

  return { view, limits, measure, zoomBy, reset, handlers };
}
